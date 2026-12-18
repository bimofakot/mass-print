package com.massbim.massprint.printer.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.model.PrinterTransport
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper
import com.massbim.massprint.printer.protocol.ProtocolDetector
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Bluetooth Dual Stack transport supporting:
 * 1) Classic SPP (withTimeoutOrNull(8000) + RFCOMM channel 1 fallback)
 * 2) BLE GATT (CompletableDeferred on onMtuChanged & onCharacteristicWrite + WRITE_TYPE fallback)
 * with mandatory 15-20 ms buffer pacing per 512-1024 byte block.
 */
class BluetoothPrinterTransport(private val context: Context) {

    private val bluetoothManager: BluetoothManager? =
        context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    fun isBluetoothAvailable(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun getBondedPrinters(): List<DiscoveredPrinter> {
        val adapter = bluetoothAdapter ?: return emptyList()
        if (!JustInTimePermissionHelper.hasBluetoothPermissions(context)) return emptyList()
        return runCatching {
            adapter.bondedDevices.orEmpty().map { device ->
                device.toDiscoveredPrinter()
            }
        }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    suspend fun discoverNearbyPrinters(scanDurationMs: Long = 4500L): List<DiscoveredPrinter> =
        withContext(Dispatchers.Main) {
            val adapter = bluetoothAdapter ?: return@withContext emptyList()
            if (!adapter.isEnabled || !JustInTimePermissionHelper.hasBluetoothPermissions(context)) {
                return@withContext emptyList()
            }

            val foundMap = linkedMapOf<String, DiscoveredPrinter>()
            getBondedPrinters().forEach { foundMap[it.id] = it }

            val classicReceiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    if (intent?.action == BluetoothDevice.ACTION_FOUND) {
                        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                        if (device != null && !device.name.isNullOrBlank()) {
                            val printer = device.toDiscoveredPrinter()
                            foundMap[printer.id] = printer
                        }
                    }
                }
            }

            val bleCallback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult?) {
                    val device = result?.device ?: return
                    val name = device.name ?: result.scanRecord?.deviceName ?: return
                    val printer = device.toDiscoveredPrinter(
                        overrideName = name,
                        forceBle = true,
                    )
                    if (!foundMap.containsKey("bt_spp:${device.address}")) {
                        foundMap[printer.id] = printer
                    }
                }
            }

            val filter = IntentFilter(BluetoothDevice.ACTION_FOUND)
            JustInTimePermissionHelper.registerSystemReceiver(context, classicReceiver, filter)
            val leScanner = adapter.bluetoothLeScanner
            try {
                try { adapter.startDiscovery() } catch (_: Throwable) {}
                try {
                    leScanner?.startScan(
                        null,
                        ScanSettings.Builder()
                            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                            .build(),
                        bleCallback,
                    )
                } catch (_: Throwable) {}
                delay(scanDurationMs)
            } finally {
                try { adapter.cancelDiscovery() } catch (_: Throwable) {}
                try { leScanner?.stopScan(bleCallback) } catch (_: Throwable) {}
                try { context.unregisterReceiver(classicReceiver) } catch (_: Throwable) {}
            }

            foundMap.values.toList()
        }

    @SuppressLint("MissingPermission")
    suspend fun openSession(printer: DiscoveredPrinter): BluetoothPrintSession {
        val adapter = bluetoothAdapter
            ?: throw IOException("Adaptor Bluetooth tidak tersedia di perangkat ini.")
        if (!adapter.isEnabled) {
            throw IOException("Bluetooth belum dinyalakan. Aktifkan Bluetooth terlebih dahulu.")
        }
        if (!JustInTimePermissionHelper.hasBluetoothPermissions(context)) {
            throw SecurityException("Izin Bluetooth belum diberikan.")
        }
        val address = printer.bluetoothAddress
            ?: throw IOException("Alamat MAC printer Bluetooth tidak valid.")
        val device = adapter.getRemoteDevice(address)

        return if (printer.transport == PrinterTransport.BLUETOOTH_BLE) {
            openBleGattSession(device)
        } else {
            openClassicSppSession(device)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun openClassicSppSession(device: BluetoothDevice): BluetoothPrintSession =
        withContext(Dispatchers.IO) {
            try { bluetoothAdapter?.cancelDiscovery() } catch (_: Throwable) {}

            val connectedSocket: BluetoothSocket? = withTimeoutOrNull(SPP_CONNECT_TIMEOUT_MS) {
                // Primary SPP UUID attempt
                val primary = runCatching {
                    device.createRfcommSocketToServiceRecord(SPP_UUID).also { it.connect() }
                }.getOrNull()
                if (primary != null && primary.isConnected) return@withTimeoutOrNull primary

                // Fallback RFCOMM Channel 1 via reflection (handles cheap Chinese 58mm/80mm thermal printers)
                runCatching {
                    val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    val fallbackSocket = method.invoke(device, 1) as BluetoothSocket
                    fallbackSocket.connect()
                    fallbackSocket
                }.getOrNull()
            }

            val socket = connectedSocket
                ?: throw IOException("Gagal terhubung ke printer Bluetooth dalam 8 detik. Pastikan printer menyala & tidak dipakai HP lain.")

            ClassicSppSession(socket)
        }

    @SuppressLint("MissingPermission")
    private suspend fun openBleGattSession(device: BluetoothDevice): BluetoothPrintSession {
        val connectedDeferred = CompletableDeferred<Unit>()
        val mtuDeferred = CompletableDeferred<Int>()
        val servicesDeferred = CompletableDeferred<List<BluetoothGattCharacteristic>>()
        var pendingWriteDeferred: CompletableDeferred<Int>? = null

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS && !connectedDeferred.isCompleted) {
                    connectedDeferred.completeExceptionally(
                        IOException("Koneksi BLE GATT gagal (status $status)."),
                    )
                    return
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    if (!connectedDeferred.isCompleted) connectedDeferred.complete(Unit)
                    val mtuRequested = gatt.requestMtu(512)
                    if (!mtuRequested && !mtuDeferred.isCompleted) {
                        mtuDeferred.complete(23)
                        gatt.discoverServices()
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (!connectedDeferred.isCompleted) {
                        connectedDeferred.completeExceptionally(IOException("Printer BLE terputus."))
                    }
                    pendingWriteDeferred?.complete(BluetoothGatt.GATT_FAILURE)
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                if (!mtuDeferred.isCompleted) {
                    mtuDeferred.complete(if (status == BluetoothGatt.GATT_SUCCESS) mtu else 23)
                }
                gatt.discoverServices()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    if (!servicesDeferred.isCompleted) {
                        servicesDeferred.completeExceptionally(
                            IOException("Gagal membaca layanan GATT printer (status $status)."),
                        )
                    }
                    return
                }
                val writable = gatt.services.orEmpty()
                    .flatMap { it.characteristics.orEmpty() }
                    .filter { char ->
                        (char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0 ||
                            (char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                    }
                if (!servicesDeferred.isCompleted) {
                    servicesDeferred.complete(writable)
                }
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) {
                pendingWriteDeferred?.complete(status)
            }
        }

        @Suppress("DEPRECATION")
        val gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            ?: throw IOException("Tidak dapat memulai koneksi BLE GATT.")

        try {
            withTimeoutOrNull(SPP_CONNECT_TIMEOUT_MS) { connectedDeferred.await() }
                ?: throw IOException("Waktu tunggu koneksi BLE GATT habis.")
            val negotiatedMtu = withTimeoutOrNull(2500L) { mtuDeferred.await() } ?: 23
            val writableCharacteristics = withTimeoutOrNull(3500L) { servicesDeferred.await() }
                .orEmpty()
            val targetChar = writableCharacteristics.firstOrNull {
                (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            } ?: writableCharacteristics.firstOrNull()
                ?: throw IOException("Printer BLE tidak memiliki karakteristik tulis cetak.")

            return BleGattSession(
                gatt = gatt,
                characteristic = targetChar,
                payloadChunkSize = (negotiatedMtu - 3).coerceIn(20, 512),
                registerWriteWaiter = { deferred -> pendingWriteDeferred = deferred },
            )
        } catch (t: Throwable) {
            try { gatt.disconnect() } catch (_: Throwable) {}
            try { gatt.close() } catch (_: Throwable) {}
            throw t
        }
    }

    @SuppressLint("MissingPermission")
    private fun BluetoothDevice.toDiscoveredPrinter(
        overrideName: String? = null,
        forceBle: Boolean = false,
    ): DiscoveredPrinter {
        val rawName = overrideName ?: runCatching { name }.getOrNull()
        val detected = ProtocolDetector.detectBluetoothPrinter(rawName)
        val isBle = forceBle || runCatching { type == BluetoothDevice.DEVICE_TYPE_LE }.getOrDefault(false)
        val transport = if (isBle) PrinterTransport.BLUETOOTH_BLE else PrinterTransport.BLUETOOTH_SPP
        val prefix = if (isBle) "bt_ble" else "bt_spp"
        return DiscoveredPrinter(
            id = "$prefix:$address",
            displayName = detected.displayName,
            transport = transport,
            protocolFamily = detected.protocolFamily,
            bluetoothAddress = address,
            bluetoothName = rawName,
            capabilitiesSummary = detected.capabilitiesSummary,
            supportedPapers = detected.supportedPapers,
            defaultPaper = detected.defaultPaper,
            thermalDotsWidth = detected.thermalDotsWidth,
        )
    }

    interface BluetoothPrintSession : AutoCloseable {
        suspend fun writePaced(data: ByteArray): Long
    }

    private class ClassicSppSession(
        private val socket: BluetoothSocket,
    ) : BluetoothPrintSession {
        private val outputStream = socket.outputStream

        override suspend fun writePaced(data: ByteArray): Long = withContext(Dispatchers.IO) {
            var offset = 0
            var total = 0L
            while (offset < data.size) {
                coroutineContext.ensureActive()
                val blockSize = minOf(SPP_PACING_BLOCK_BYTES, data.size - offset)
                outputStream.write(data, offset, blockSize)
                outputStream.flush()
                offset += blockSize
                total += blockSize
                // Mandatory 15-20 ms UART buffer pacing to prevent scrambled receipt output
                delay(BUFFER_PACING_DELAY_MS)
            }
            total
        }

        override fun close() {
            try { outputStream.flush() } catch (_: Throwable) {}
            try { socket.close() } catch (_: Throwable) {}
        }
    }

    @SuppressLint("MissingPermission")
    private class BleGattSession(
        private val gatt: BluetoothGatt,
        private val characteristic: BluetoothGattCharacteristic,
        private val payloadChunkSize: Int,
        private val registerWriteWaiter: (CompletableDeferred<Int>) -> Unit,
    ) : BluetoothPrintSession {

        private var preferNoResponse =
            (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0

        override suspend fun writePaced(data: ByteArray): Long = withContext(Dispatchers.IO) {
            var offset = 0
            var total = 0L
            while (offset < data.size) {
                coroutineContext.ensureActive()
                val chunkLen = minOf(payloadChunkSize, data.size - offset)
                val chunk = data.copyOfRange(offset, offset + chunkLen)
                val primaryType = if (preferNoResponse) {
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                } else {
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                }

                var status = sendSingleBlePacket(chunk, primaryType)
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    // Fallback between WRITE_TYPE_NO_RESPONSE and WRITE_TYPE_DEFAULT
                    preferNoResponse = !preferNoResponse
                    val fallbackType = if (preferNoResponse) {
                        BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    } else {
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    }
                    status = sendSingleBlePacket(chunk, fallbackType)
                }
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    throw IOException("Gagal menulis blok BLE GATT (status $status).")
                }

                offset += chunkLen
                total += chunkLen
                delay(BUFFER_PACING_DELAY_MS)
            }
            total
        }

        private suspend fun sendSingleBlePacket(chunk: ByteArray, writeType: Int): Int {
            val deferred = CompletableDeferred<Int>()
            registerWriteWaiter(deferred)
            val initiated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(characteristic, chunk, writeType) == BluetoothGatt.GATT_SUCCESS ||
                    gatt.writeCharacteristic(characteristic, chunk, writeType) == 0
            } else {
                @Suppress("DEPRECATION")
                characteristic.writeType = writeType
                @Suppress("DEPRECATION")
                characteristic.value = chunk
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(characteristic)
            }
            if (!initiated) return BluetoothGatt.GATT_FAILURE
            return withTimeoutOrNull(2500L) { deferred.await() } ?: BluetoothGatt.GATT_FAILURE
        }

        override fun close() {
            try { gatt.disconnect() } catch (_: Throwable) {}
            try { gatt.close() } catch (_: Throwable) {}
        }
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val SPP_CONNECT_TIMEOUT_MS = 8000L
        const val SPP_PACING_BLOCK_BYTES = 768 // Within 512-1024 byte pacing window
        const val BUFFER_PACING_DELAY_MS = 18L // Within 15-20 ms pacing window
    }
}
