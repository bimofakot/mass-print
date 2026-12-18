package com.massbim.massprint.scanner.escl

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper
import com.massbim.massprint.printer.transport.UsbPrinterTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executor
import javax.net.ssl.SSLSocketFactory
import kotlin.coroutines.coroutineContext

interface EsclHttpClient {
    suspend fun execute(
        scanner: DiscoveredEsclScanner,
        method: String,
        path: String,
        contentType: String? = null,
        bodyBytes: ByteArray? = null,
        timeoutMs: Int = 25_000,
    ): EsclHttpResponse
}

/**
 * Discovers eSCL/AirScan scanners over Wi-Fi mDNS (_uscan._tcp / System Picker)
 * and USB OTG (IPP-over-USB Class 7 / SubClass 1 / Protocol 4), and executes HTTP/1.1 calls.
 */
class EsclHardwareTransport(private val context: Context) : EsclHttpClient {

    private val appContext: Context = context.applicationContext
    private val usbManager: UsbManager? =
        appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
    private val nsdManager: NsdManager? =
        appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager

    fun isUsbHostSupported(): Boolean = JustInTimePermissionHelper.hasUsbHostSupport(appContext)

    fun discoverUsbScanners(): List<DiscoveredEsclScanner> {
        val manager = usbManager ?: return emptyList()
        if (!isUsbHostSupported()) return emptyList()

        return manager.deviceList.values.mapNotNull { device ->
            val ippUsbIntf = findIppOverUsbInterface(device) ?: return@mapNotNull null
            val hasPerm = manager.hasPermission(device)
            val modelLabel = listOfNotNull(
                device.manufacturerName?.takeIf { it.isNotBlank() },
                device.productName?.takeIf { it.isNotBlank() },
            ).joinToString(" ").ifBlank {
                "Scanner USB (%04X:%04X)".format(device.vendorId, device.productId)
            }
            DiscoveredEsclScanner(
                id = "escl_usb:${device.vendorId}:${device.productId}:${device.deviceName}",
                displayName = modelLabel,
                transport = EsclTransportType.USB_IPP_OVER_USB,
                resourceRoot = "eSCL",
                usbDeviceName = device.deviceName,
                vendorId = device.vendorId,
                productId = device.productId,
                usbInterfaceNumber = ippUsbIntf.id,
                needsPermission = !hasPerm,
                capabilitiesSummary = if (hasPerm) {
                    "IPP-over-USB eSCL (Class 7 / P4)"
                } else {
                    "Perlu izin akses USB OTG (ketuk untuk izinkan)"
                },
            )
        }
    }

    fun findUsbDevice(scanner: DiscoveredEsclScanner): UsbDevice? {
        val manager = usbManager ?: return null
        val byName = scanner.usbDeviceName?.let { manager.deviceList[it] }
        if (byName != null && findIppOverUsbInterface(byName) != null) return byName
        return manager.deviceList.values.firstOrNull { dev ->
            findIppOverUsbInterface(dev) != null &&
                (scanner.vendorId == null || dev.vendorId == scanner.vendorId) &&
                (scanner.productId == null || dev.productId == scanner.productId)
        }
    }

    fun requestUsbPermission(scanner: DiscoveredEsclScanner): Boolean {
        val manager = usbManager ?: return false
        val device = findUsbDevice(scanner) ?: return false
        val pendingIntent = JustInTimePermissionHelper.createUsbPermissionPendingIntent(appContext)
        manager.requestPermission(device, pendingIntent)
        return true
    }

    suspend fun discoverWifiScanners(
        preferSystemPicker: Boolean = true,
        timeoutMs: Long = 5_000L,
    ): List<DiscoveredEsclScanner> = withContext(Dispatchers.Main) {
        val manager = nsdManager ?: return@withContext emptyList()
        val results = linkedMapOf<String, DiscoveredEsclScanner>()

        if (preferSystemPicker && trySystemPickerDiscovery(manager, results)) {
            return@withContext results.values.toList()
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                resolveServiceCompat(manager, serviceInfo) { resolved ->
                    extractWifiScannerFromService(resolved)?.let { scanner ->
                        results[scanner.id] = scanner
                    }
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

        try {
            manager.discoverServices(SERVICE_TYPE_ESCL, NsdManager.PROTOCOL_DNS_SD, listener)
            delay(timeoutMs)
        } catch (_: Throwable) {
            // Permission or network unavailable handled gracefully by caller
        } finally {
            try {
                manager.stopServiceDiscovery(listener)
            } catch (_: Throwable) {
            }
        }

        results.values.toList()
    }

    private suspend fun trySystemPickerDiscovery(
        manager: NsdManager,
        results: MutableMap<String, DiscoveredEsclScanner>,
    ): Boolean {
        if (Build.VERSION.SDK_INT < 35) return false
        return runCatching {
            val discoveryRequestClass = Class.forName("android.net.nsd.DiscoveryRequest")
            val flagShowPicker = discoveryRequestClass.getField("FLAG_SHOW_PICKER").getInt(null)
            val builderClass = Class.forName("android.net.nsd.DiscoveryRequest\$Builder")
            val builder = builderClass
                .getConstructor(String::class.java, Int::class.javaPrimitiveType)
                .newInstance(SERVICE_TYPE_ESCL, NsdManager.PROTOCOL_DNS_SD)
            builderClass.getMethod("setFlags", Int::class.javaPrimitiveType).invoke(builder, flagShowPicker)
            val request = builderClass.getMethod("build").invoke(builder)

            val pickedDeferred = CompletableDeferred<Unit>()
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    resolveServiceCompat(manager, serviceInfo) { resolved ->
                        extractWifiScannerFromService(resolved, fromSystemPicker = true)?.let { scanner ->
                            results[scanner.id] = scanner
                            if (!pickedDeferred.isCompleted) pickedDeferred.complete(Unit)
                        }
                    }
                }
                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) {
                    if (!pickedDeferred.isCompleted) pickedDeferred.complete(Unit)
                }
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    if (!pickedDeferred.isCompleted) pickedDeferred.complete(Unit)
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }

            val discoverMethod = NsdManager::class.java.getMethod(
                "discoverServices",
                discoveryRequestClass,
                Executor::class.java,
                NsdManager.DiscoveryListener::class.java,
            )
            discoverMethod.invoke(manager, request, appContext.mainExecutor, listener)
            withTimeoutOrNull(12_000L) { pickedDeferred.await() }
            try {
                manager.stopServiceDiscovery(listener)
            } catch (_: Throwable) {
            }
            results.isNotEmpty()
        }.getOrDefault(false)
    }

    private fun resolveServiceCompat(
        manager: NsdManager,
        serviceInfo: NsdServiceInfo,
        onResolved: (NsdServiceInfo) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                override fun onServiceUpdated(updated: NsdServiceInfo) {
                    onResolved(updated)
                    try {
                        manager.unregisterServiceInfoCallback(this)
                    } catch (_: Throwable) {
                    }
                }
                override fun onServiceLost() = Unit
                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            try {
                manager.registerServiceInfoCallback(serviceInfo, appContext.mainExecutor, callback)
            } catch (_: Throwable) {
            }
        } else {
            @Suppress("DEPRECATION")
            manager.resolveService(
                serviceInfo,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        onResolved(resolved)
                    }
                },
            )
        }
    }

    private fun extractWifiScannerFromService(
        resolved: NsdServiceInfo,
        fromSystemPicker: Boolean = false,
    ): DiscoveredEsclScanner? {
        val host = extractHostAddress(resolved) ?: return null
        val port = resolved.port.takeIf { it > 0 } ?: 80
        val rsAttr = resolved.attributes["rs"]?.let { String(it, Charsets.UTF_8) }
        val resourceRoot = EsclXmlCodec.normalizeResourceRoot(rsAttr)
        val tyAttr = resolved.attributes["ty"]?.let { String(it, Charsets.UTF_8).trim() }
        val displayName = tyAttr?.takeIf { it.isNotBlank() }
            ?: resolved.serviceName.ifBlank { "Scanner Wi-Fi ($host)" }
        val isTls = resolved.serviceType.contains("_uscans", ignoreCase = true) || port == 443
        val suffix = if (fromSystemPicker) " (Pemilih Sistem)" else ""
        return DiscoveredEsclScanner(
            id = "escl_wifi:$host:$port",
            displayName = displayName,
            transport = EsclTransportType.WIFI_MDNS,
            wifiHost = host,
            wifiPort = port,
            useTls = isTls,
            resourceRoot = resourceRoot,
            capabilitiesSummary = "Wi-Fi AirScan$suffix • $host:$port/$resourceRoot",
        )
    }

    private fun extractHostAddress(info: NsdServiceInfo): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hostAddrs = info.hostAddresses
            val ipv4 = hostAddrs.firstOrNull { !it.hostAddress.orEmpty().contains(":") }
            return (ipv4 ?: hostAddrs.firstOrNull())?.hostAddress
        }
        @Suppress("DEPRECATION")
        return info.host?.hostAddress
    }

    fun createManualWifiScanner(
        host: String,
        port: Int = 80,
        name: String? = null,
        resourceRoot: String = "eSCL",
    ): DiscoveredEsclScanner {
        val cleanHost = host.trim()
        val safePort = port.coerceIn(1, 65535)
        val root = EsclXmlCodec.normalizeResourceRoot(resourceRoot)
        return DiscoveredEsclScanner(
            id = "escl_wifi:$cleanHost:$safePort",
            displayName = name?.takeIf { it.isNotBlank() } ?: "Scanner eSCL ($cleanHost)",
            transport = EsclTransportType.WIFI_MDNS,
            wifiHost = cleanHost,
            wifiPort = safePort,
            useTls = safePort == 443,
            resourceRoot = root,
            capabilitiesSummary = "Wi-Fi eSCL Manual • $cleanHost:$safePort/$root",
        )
    }

    override suspend fun execute(
        scanner: DiscoveredEsclScanner,
        method: String,
        path: String,
        contentType: String?,
        bodyBytes: ByteArray?,
        timeoutMs: Int,
    ): EsclHttpResponse {
        return when (scanner.transport) {
            EsclTransportType.WIFI_MDNS -> executeWifiHttp(scanner, method, path, contentType, bodyBytes, timeoutMs)
            EsclTransportType.USB_IPP_OVER_USB -> executeUsbHttp(scanner, method, path, contentType, bodyBytes, timeoutMs)
        }
    }

    private suspend fun executeWifiHttp(
        scanner: DiscoveredEsclScanner,
        method: String,
        path: String,
        contentType: String?,
        bodyBytes: ByteArray?,
        timeoutMs: Int,
    ): EsclHttpResponse = withContext(Dispatchers.IO) {
        val host = scanner.wifiHost
            ?: throw IOException("Alamat IP scanner Wi-Fi tidak tersedia.")
        val port = scanner.wifiPort.coerceIn(1, 65535)
        val reqBytes = buildHttpRequestBytes(
            method = method,
            path = path,
            hostHeader = "$host:$port",
            contentType = contentType,
            bodyBytes = bodyBytes,
        )

        val socket: Socket = if (scanner.useTls || port == 443) {
            SSLSocketFactory.getDefault().createSocket()
        } else {
            Socket()
        }

        socket.use { sock ->
            sock.soTimeout = timeoutMs
            sock.connect(InetSocketAddress(host, port), 6_000)

            val out = sock.getOutputStream()
            var offset = 0
            while (offset < reqBytes.size) {
                coroutineContext.ensureActive()
                val chunk = minOf(SOCKET_CHUNK_BYTES, reqBytes.size - offset)
                out.write(reqBytes, offset, chunk)
                offset += chunk
            }
            out.flush()

            val input = sock.getInputStream()
            val responseBuf = ByteArrayOutputStream()
            val tmp = ByteArray(8192)
            while (responseBuf.size() < MAX_RESPONSE_BYTES) {
                coroutineContext.ensureActive()
                val read = try {
                    input.read(tmp)
                } catch (_: Throwable) {
                    -1
                }
                if (read <= 0) break
                responseBuf.write(tmp, 0, read)
            }
            EsclXmlCodec.parseHttpResponse(responseBuf.toByteArray())
        }
    }

    private suspend fun executeUsbHttp(
        scanner: DiscoveredEsclScanner,
        method: String,
        path: String,
        contentType: String?,
        bodyBytes: ByteArray?,
        timeoutMs: Int,
    ): EsclHttpResponse = withContext(Dispatchers.IO) {
        val manager = usbManager
            ?: throw IOException("Layanan USB Host tidak tersedia di perangkat ini.")
        val device = findUsbDevice(scanner)
            ?: throw IOException("Scanner USB tidak terdeteksi. Pastikan kabel USB OTG terpasang.")
        if (!manager.hasPermission(device)) {
            throw SecurityException("Izin akses USB untuk scanner belum diberikan.")
        }
        val ippUsbIntf = findIppOverUsbInterface(device)
            ?: throw IOException("Perangkat USB tidak mendukung antarmuka IPP-over-USB (Class 7 / SubClass 1 / Protocol 4).")

        var bulkOut: UsbEndpoint? = null
        var bulkIn: UsbEndpoint? = null
        for (i in 0 until ippUsbIntf.endpointCount) {
            val ep = ippUsbIntf.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_OUT && bulkOut == null) bulkOut = ep
                if (ep.direction == UsbConstants.USB_DIR_IN && bulkIn == null) bulkIn = ep
            }
        }
        val outEndpoint = bulkOut ?: throw IOException("Endpoint Bulk-OUT USB tidak ditemukan.")
        val inEndpoint = bulkIn ?: throw IOException("Endpoint Bulk-IN USB tidak ditemukan.")

        val conn = manager.openDevice(device)
            ?: throw IOException("Gagal membuka koneksi USB ke scanner.")
        if (!conn.claimInterface(ippUsbIntf, true)) {
            try { conn.close() } catch (_: Throwable) {}
            throw IOException("Gagal mengklaim antarmuka IPP-over-USB (Protocol 4).")
        }

        try {
            if (UsbPrinterTransport.isSamsungDevice()) {
                delay(UsbPrinterTransport.SAMSUNG_STABILIZATION_DELAY_MS)
            }

            val reqBytes = buildHttpRequestBytes(
                method = method,
                path = path,
                hostHeader = "localhost",
                contentType = contentType,
                bodyBytes = bodyBytes,
            )

            var offset = 0
            while (offset < reqBytes.size) {
                coroutineContext.ensureActive()
                val chunkLen = minOf(UsbPrinterTransport.MAX_BULK_CHUNK_BYTES, reqBytes.size - offset)
                val slice = if (offset == 0 && chunkLen == reqBytes.size) {
                    reqBytes
                } else {
                    reqBytes.copyOfRange(offset, offset + chunkLen)
                }
                val sent = conn.bulkTransfer(outEndpoint, slice, slice.size, 8_000)
                if (sent <= 0) {
                    throw IOException("Pengiriman perintah eSCL melalui USB terhenti ($sent).")
                }
                offset += sent
            }

            val responseBuf = ByteArrayOutputStream()
            val packetSize = inEndpoint.maxPacketSize.coerceAtLeast(512).coerceAtMost(16 * 1024)
            val readBuf = ByteArray(packetSize)
            val deadline = System.currentTimeMillis() + timeoutMs.toLong()
            var consecutiveEmptyReads = 0

            while (responseBuf.size() < MAX_RESPONSE_BYTES && System.currentTimeMillis() < deadline) {
                coroutineContext.ensureActive()
                val read = conn.bulkTransfer(inEndpoint, readBuf, readBuf.size, 1_500)
                if (read > 0) {
                    consecutiveEmptyReads = 0
                    responseBuf.write(readBuf, 0, read)
                    val snapshot = responseBuf.toByteArray()
                    if (EsclXmlCodec.hasCompleteHttpResponse(snapshot, snapshot.size)) {
                        return@withContext EsclXmlCodec.parseHttpResponse(snapshot)
                    }
                } else {
                    consecutiveEmptyReads++
                    val snapshot = responseBuf.toByteArray()
                    if (snapshot.isNotEmpty() && consecutiveEmptyReads >= 2) {
                        break
                    }
                    if (consecutiveEmptyReads >= 10 && snapshot.isEmpty()) {
                        break
                    }
                }
            }

            EsclXmlCodec.parseHttpResponse(responseBuf.toByteArray())
        } finally {
            try { conn.releaseInterface(ippUsbIntf) } catch (_: Throwable) {}
            try { conn.close() } catch (_: Throwable) {}
        }
    }

    companion object {
        const val SERVICE_TYPE_ESCL = "_uscan._tcp"
        const val SOCKET_CHUNK_BYTES = 16 * 1024
        const val MAX_RESPONSE_BYTES = 32 * 1024 * 1024

        fun isIppOverUsbInterface(
            interfaceClass: Int,
            interfaceSubclass: Int,
            interfaceProtocol: Int,
        ): Boolean {
            return interfaceClass == UsbConstants.USB_CLASS_PRINTER &&
                interfaceSubclass == 1 &&
                interfaceProtocol == 4
        }

        fun findIppOverUsbInterface(device: UsbDevice): UsbInterface? {
            for (i in 0 until device.interfaceCount) {
                val intf = device.getInterface(i)
                if (isIppOverUsbInterface(intf.interfaceClass, intf.interfaceSubclass, intf.interfaceProtocol)) {
                    return intf
                }
            }
            return null
        }

        fun buildHttpRequestBytes(
            method: String,
            path: String,
            hostHeader: String,
            contentType: String?,
            bodyBytes: ByteArray?,
        ): ByteArray {
            val cleanPath = if (path.startsWith("/")) path else "/$path"
            val header = buildString {
                append("$method $cleanPath HTTP/1.1\r\n")
                append("Host: $hostHeader\r\n")
                append("Accept: */*\r\n")
                if (!contentType.isNullOrBlank()) {
                    append("Content-Type: $contentType\r\n")
                }
                if (bodyBytes != null && bodyBytes.isNotEmpty()) {
                    append("Content-Length: ${bodyBytes.size}\r\n")
                }
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.US_ASCII)

            return if (bodyBytes != null && bodyBytes.isNotEmpty()) {
                header + bodyBytes
            } else {
                header
            }
        }
    }
}
