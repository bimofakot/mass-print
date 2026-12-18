package com.massbim.massprint.printer.transport

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.model.Ieee1284DeviceId
import com.massbim.massprint.printer.model.PrinterHardwareStatus
import com.massbim.massprint.printer.model.PrinterStatusReport
import com.massbim.massprint.printer.model.PrinterTransport
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper
import com.massbim.massprint.printer.protocol.ProtocolDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.coroutineContext

class UsbPrinterTransport(private val context: Context) {

    private val usbManager: UsbManager? =
        context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager

    fun isUsbHostSupported(): Boolean = JustInTimePermissionHelper.hasUsbHostSupport(context)

    fun scanConnectedPrinters(): List<DiscoveredPrinter> {
        val manager = usbManager ?: return emptyList()
        if (!isUsbHostSupported()) return emptyList()

        return manager.deviceList.values.mapNotNull { device ->
            val printerInterface = findPrinterInterface(device) ?: return@mapNotNull null
            val hasPermission = manager.hasPermission(device)
            val ieee1284 = if (hasPermission) {
                readIeee1284DeviceId(manager, device, printerInterface)
            } else {
                null
            }
            val detected = ProtocolDetector.detectUsbPrinter(
                vendorId = ieee1284?.vid ?: device.vendorId,
                productId = ieee1284?.pid ?: device.productId,
                interfaceProtocol = printerInterface.interfaceProtocol,
                ieee1284 = ieee1284,
                fallbackProductName = device.productName,
                fallbackManufacturer = device.manufacturerName,
            )
            DiscoveredPrinter(
                id = "usb:${device.vendorId}:${device.productId}:${device.deviceName}",
                displayName = detected.displayName,
                transport = PrinterTransport.USB_OTG,
                protocolFamily = detected.protocolFamily,
                vendorId = ieee1284?.vid ?: device.vendorId,
                productId = ieee1284?.pid ?: device.productId,
                manufacturer = ieee1284?.mfg?.takeIf { it.isNotBlank() } ?: device.manufacturerName,
                modelName = ieee1284?.mdl?.takeIf { it.isNotBlank() } ?: device.productName,
                commandSets = ieee1284?.cmd.orEmpty(),
                usbDeviceName = device.deviceName,
                usbInterfaceNumber = printerInterface.id,
                usbInterfaceProtocol = printerInterface.interfaceProtocol,
                capabilitiesSummary = if (hasPermission) {
                    detected.capabilitiesSummary
                } else {
                    "Perlu izin akses USB OTG (ketuk untuk izinkan)"
                },
                supportedPapers = detected.supportedPapers,
                defaultPaper = detected.defaultPaper,
                thermalDotsWidth = detected.thermalDotsWidth,
                isUnsupportedGdi = detected.isUnsupportedGdi,
                gdiWarningMessage = detected.gdiWarningMessage,
                needsPermission = !hasPermission,
            )
        }
    }

    fun findUsbDevice(printer: DiscoveredPrinter): UsbDevice? {
        val manager = usbManager ?: return null
        val byName = printer.usbDeviceName?.let { manager.deviceList[it] }
        if (byName != null && findPrinterInterface(byName) != null) return byName
        return manager.deviceList.values.firstOrNull { dev ->
            findPrinterInterface(dev) != null &&
                (printer.vendorId == null || dev.vendorId == printer.vendorId) &&
                (printer.productId == null || dev.productId == printer.productId)
        }
    }

    fun hasPermission(device: UsbDevice): Boolean {
        return usbManager?.hasPermission(device) == true
    }

    fun requestPermission(device: UsbDevice) {
        val manager = usbManager ?: return
        val pendingIntent = JustInTimePermissionHelper.createUsbPermissionPendingIntent(context)
        manager.requestPermission(device, pendingIntent)
    }

    suspend fun openSession(printer: DiscoveredPrinter): UsbOpenSession = withContext(Dispatchers.IO) {
        val manager = usbManager ?: throw IOException("Layanan USB Host tidak tersedia di perangkat ini.")
        val device = findUsbDevice(printer)
            ?: throw IOException("Printer USB tidak ditemukan. Pastikan kabel USB OTG terpasang erat.")
        if (!manager.hasPermission(device)) {
            throw SecurityException("Izin akses USB belum diberikan.")
        }
        val printerInterface = findPrinterInterface(device)
            ?: throw IOException("Antarmuka Printer (USB Class 7) tidak ditemukan pada perangkat ini.")

        val endpoints = resolveEndpoints(printerInterface)
        val bulkOut = endpoints.bulkOut
            ?: throw IOException("Endpoint Bulk-OUT printer USB tidak ditemukan.")

        val connection = manager.openDevice(device)
            ?: throw IOException("Gagal membuka koneksi ke printer USB. Lepas dan pasang ulang kabel OTG.")

        // Claim ONLY USB_CLASS_PRINTER (7) so Scanner interface (0xFF) on MFP like Epson L350 stays untouched
        if (!connection.claimInterface(printerInterface, true)) {
            connection.close()
            throw IOException("Gagal mengklaim antarmuka Printer USB Class 7.")
        }

        // Samsung USB host controllers benefit from a 150 ms stabilization pause after claiming interface
        if (isSamsungDevice()) {
            delay(SAMSUNG_STABILIZATION_DELAY_MS)
        }

        UsbOpenSession(
            device = device,
            printerInterface = printerInterface,
            connection = connection,
            bulkOut = bulkOut,
            bulkIn = endpoints.bulkIn,
        )
    }

    private fun readIeee1284DeviceId(
        manager: UsbManager,
        device: UsbDevice,
        printerInterface: UsbInterface,
    ): Ieee1284DeviceId? {
        val conn = manager.openDevice(device) ?: return null
        return try {
            if (!conn.claimInterface(printerInterface, true)) return null
            val buffer = ByteArray(1024)
            val read = conn.controlTransfer(
                USB_REQUEST_TYPE_CLASS_IN,
                USB_REQ_GET_DEVICE_ID,
                0,
                printerInterface.id,
                buffer,
                buffer.size,
                1500,
            )
            Ieee1284DeviceId.parseFromUsbControlBuffer(buffer, read)
        } catch (_: Throwable) {
            null
        } finally {
            try { conn.releaseInterface(printerInterface) } catch (_: Throwable) {}
            try { conn.close() } catch (_: Throwable) {}
        }
    }

    class UsbOpenSession(
        val device: UsbDevice,
        private val printerInterface: UsbInterface,
        private val connection: UsbDeviceConnection,
        private val bulkOut: UsbEndpoint,
        private val bulkIn: UsbEndpoint?,
    ) : AutoCloseable {

        suspend fun writeChunked(data: ByteArray, timeoutMs: Int = 10_000): Long = withContext(Dispatchers.IO) {
            var offset = 0
            var totalSent = 0L
            while (offset < data.size) {
                coroutineContext.ensureActive()
                val chunkSize = minOf(MAX_BULK_CHUNK_BYTES, data.size - offset)
                val slice = if (offset == 0 && chunkSize == data.size) {
                    data
                } else {
                    data.copyOfRange(offset, offset + chunkSize)
                }
                val transferred = connection.bulkTransfer(bulkOut, slice, slice.size, timeoutMs)
                if (transferred <= 0) {
                    throw IOException("Pengiriman data USB terhenti pada byte $offset/${data.size} (kode $transferred).")
                }
                offset += transferred
                totalSent += transferred
            }
            totalSent
        }

        fun pollPrinterStatus(): PrinterStatusReport {
            // 1. IEEE-1284 GET_PORT_STATUS (0xA1, 0x01)
            val statusByteBuf = ByteArray(1)
            val statusControlRead = runCatching {
                connection.controlTransfer(
                    USB_REQUEST_TYPE_CLASS_IN,
                    USB_REQ_GET_PORT_STATUS,
                    0,
                    printerInterface.id,
                    statusByteBuf,
                    1,
                    400,
                )
            }.getOrDefault(-1)
            val portStatus = if (statusControlRead >= 1) statusByteBuf[0].toInt() and 0xFF else null

            // 2. Non-blocking short Bulk-IN read for Epson/Canon/HP status response packets
            val bulkInBytes = if (bulkIn != null) {
                val buf = ByteArray(minOf(bulkIn.maxPacketSize.coerceAtLeast(64), 512))
                val read = runCatching {
                    connection.bulkTransfer(bulkIn, buf, buf.size, 250)
                }.getOrDefault(-1)
                if (read > 0) buf.copyOfRange(0, read) else null
            } else {
                null
            }

            return parseUsbStatus(portStatus, bulkInBytes)
        }

        override fun close() {
            try { connection.releaseInterface(printerInterface) } catch (_: Throwable) {}
            try { connection.close() } catch (_: Throwable) {}
        }
    }

    private data class InterfaceEndpoints(
        val bulkOut: UsbEndpoint?,
        val bulkIn: UsbEndpoint?,
    )

    private fun resolveEndpoints(usbInterface: UsbInterface): InterfaceEndpoints {
        var outEp: UsbEndpoint? = null
        var inEp: UsbEndpoint? = null
        for (i in 0 until usbInterface.endpointCount) {
            val ep = usbInterface.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_OUT && outEp == null) {
                    outEp = ep
                } else if (ep.direction == UsbConstants.USB_DIR_IN && inEp == null) {
                    inEp = ep
                }
            }
        }
        return InterfaceEndpoints(bulkOut = outEp, bulkIn = inEp)
    }

    companion object {
        const val MAX_BULK_CHUNK_BYTES = 16 * 1024 // 16 KB hard ceiling per chunk
        const val SAMSUNG_STABILIZATION_DELAY_MS = 150L
        const val USB_REQUEST_TYPE_CLASS_IN = 0xA1
        const val USB_REQ_GET_DEVICE_ID = 0x00
        const val USB_REQ_GET_PORT_STATUS = 0x01

        fun findPrinterInterface(device: UsbDevice): UsbInterface? {
            for (i in 0 until device.interfaceCount) {
                val intf = device.getInterface(i)
                if (intf.interfaceClass == UsbConstants.USB_CLASS_PRINTER) {
                    return intf
                }
            }
            return null
        }

        fun isSamsungDevice(manufacturer: String = Build.MANUFACTURER): Boolean {
            return manufacturer.equals("samsung", ignoreCase = true)
        }

        /**
         * Parses IEEE-1284 GET_PORT_STATUS byte and Bulk-IN telemetry packets cleanly.
         * Standard IEEE-1284 port status bits:
         * - Bit 5 (0x20): Paper Empty (1 = paper out)
         * - Bit 4 (0x10): Select (1 = online/selected)
         * - Bit 3 (0x08): Not Error (0 = error / cover open)
         */
        fun parseUsbStatus(portStatusByte: Int?, bulkInBytes: ByteArray?): PrinterStatusReport {
            val bulkText = bulkInBytes?.let { String(it, Charsets.US_ASCII) }.orEmpty()
            val rawHex = buildString {
                if (portStatusByte != null) append("PS=${portStatusByte.toString(16).padStart(2, '0')} ")
                if (bulkInBytes != null) {
                    append(bulkInBytes.take(16).joinToString("") { "%02X".format(it) })
                }
            }.trim()

            // Check Bulk-IN textual status first (e.g. Epson @BDC ST2 / Canon IVEC XML)
            if (bulkText.contains("PE", ignoreCase = false) && bulkText.contains("ST2") ||
                bulkText.contains("PaperOut", ignoreCase = true) ||
                bulkText.contains("NoMedia", ignoreCase = true) ||
                bulkText.contains("MEDIA_EMPTY", ignoreCase = true)
            ) {
                return PrinterStatusReport(
                    status = PrinterHardwareStatus.PAPER_OUT,
                    message = "Kertas di baki printer habis. Isi kertas lalu coba lagi.",
                    rawBytesHex = rawHex,
                )
            }
            if (bulkText.contains("CoverOpen", ignoreCase = true) ||
                bulkText.contains("DoorOpen", ignoreCase = true) ||
                bulkText.contains("COVER_OPEN", ignoreCase = true)
            ) {
                return PrinterStatusReport(
                    status = PrinterHardwareStatus.COVER_OPEN,
                    message = "Penutup printer terbuka. Tutup kembali penutup printer.",
                    rawBytesHex = rawHex,
                )
            }

            if (portStatusByte != null) {
                val isPaperOut = (portStatusByte and 0x20) != 0
                val hasFault = (portStatusByte and 0x08) == 0
                if (isPaperOut) {
                    return PrinterStatusReport(
                        status = PrinterHardwareStatus.PAPER_OUT,
                        message = "Kertas habis terdeteksi oleh sensor printer.",
                        rawBytesHex = rawHex,
                    )
                }
                if (hasFault) {
                    return PrinterStatusReport(
                        status = PrinterHardwareStatus.COVER_OPEN,
                        message = "Printer melaporkan kondisi error atau penutup terbuka.",
                        rawBytesHex = rawHex,
                    )
                }
            }

            return PrinterStatusReport(
                status = PrinterHardwareStatus.READY,
                message = "Printer USB siap menerima data cetak.",
                rawBytesHex = rawHex,
            )
        }
    }
}
