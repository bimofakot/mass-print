package com.massbim.massprint.printer.transport

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.model.PrinterHardwareStatus
import com.massbim.massprint.printer.model.PrinterProtocolFamily
import com.massbim.massprint.printer.model.PrinterStatusReport
import com.massbim.massprint.printer.model.PrinterTransport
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

/**
 * Wi-Fi Local IPP discovery via NsdManager (prioritizing System Picker DiscoveryRequest.FLAG_SHOW_PICKER
 * when available, with standard mDNS _ipp._tcp fallback) and raw HTTP/1.1 + IPP Print-Job socket transport.
 */
class WifiIppTransport(private val context: Context) {

    private val nsdManager: NsdManager? =
        context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager

    suspend fun discoverWifiPrinters(
        preferSystemPicker: Boolean = true,
        timeoutMs: Long = 5000L,
    ): List<DiscoveredPrinter> = withContext(Dispatchers.Main) {
        val manager = nsdManager ?: return@withContext emptyList()
        val results = linkedMapOf<String, DiscoveredPrinter>()

        // 1. Prioritize System Picker (DiscoveryRequest.FLAG_SHOW_PICKER) when available on modern Android
        if (preferSystemPicker && trySystemPickerDiscovery(manager, results)) {
            return@withContext results.values.toList()
        }

        // 2. Standard NsdManager _ipp._tcp mDNS discovery
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                resolveServiceCompat(manager, serviceInfo) { resolved ->
                    val host = extractHostAddress(resolved) ?: return@resolveServiceCompat
                    val port = resolved.port.takeIf { it > 0 } ?: 631
                    val rp = extractResourcePath(resolved) ?: "/ipp/print"
                    val isTls = resolved.serviceType.contains("_ipps", ignoreCase = true) || port == 443
                    val id = "wifi_ipp:$host:$port"
                    results[id] = DiscoveredPrinter(
                        id = id,
                        displayName = resolved.serviceName.ifBlank { "Printer Wi-Fi ($host)" },
                        transport = PrinterTransport.WIFI_IPP,
                        protocolFamily = PrinterProtocolFamily.IPP_DIRECT,
                        wifiHost = host,
                        wifiPort = port,
                        ippResourcePath = rp,
                        useTls = isTls,
                        capabilitiesSummary = "Wi-Fi IPP • $host:$port",
                        supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                        defaultPaper = PaperSize.A4,
                    )
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

        try {
            manager.discoverServices(SERVICE_TYPE_IPP, NsdManager.PROTOCOL_DNS_SD, listener)
            delay(timeoutMs)
        } catch (_: Throwable) {
            // Permission or network unavailable handled gracefully
        } finally {
            try { manager.stopServiceDiscovery(listener) } catch (_: Throwable) {}
        }

        results.values.toList()
    }

    /**
     * Attempts Android's privacy-preserving NsdManager System Picker (DiscoveryRequest.FLAG_SHOW_PICKER)
     * via reflection/SDK check so it compiles across API 24-37 without needing ACCESS_LOCAL_NETWORK.
     */
    private suspend fun trySystemPickerDiscovery(
        manager: NsdManager,
        results: MutableMap<String, DiscoveredPrinter>,
    ): Boolean {
        if (Build.VERSION.SDK_INT < 35) return false
        return runCatching {
            val discoveryRequestClass = Class.forName("android.net.nsd.DiscoveryRequest")
            val flagField = discoveryRequestClass.getField("FLAG_SHOW_PICKER")
            val flagShowPicker = flagField.getInt(null)
            val builderClass = Class.forName("android.net.nsd.DiscoveryRequest\$Builder")
            val ctor = builderClass.getConstructor(String::class.java, Int::class.javaPrimitiveType)
            val builder = ctor.newInstance(SERVICE_TYPE_IPP, NsdManager.PROTOCOL_DNS_SD)
            builderClass.getMethod("setFlags", Int::class.javaPrimitiveType).invoke(builder, flagShowPicker)
            val request = builderClass.getMethod("build").invoke(builder)

            val pickedDeferred = CompletableDeferred<Unit>()
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    resolveServiceCompat(manager, serviceInfo) { resolved ->
                        val host = extractHostAddress(resolved) ?: return@resolveServiceCompat
                        val port = resolved.port.takeIf { it > 0 } ?: 631
                        val rp = extractResourcePath(resolved) ?: "/ipp/print"
                        val id = "wifi_ipp:$host:$port"
                        results[id] = DiscoveredPrinter(
                            id = id,
                            displayName = resolved.serviceName.ifBlank { "Printer Wi-Fi ($host)" },
                            transport = PrinterTransport.WIFI_IPP,
                            protocolFamily = PrinterProtocolFamily.IPP_DIRECT,
                            wifiHost = host,
                            wifiPort = port,
                            ippResourcePath = rp,
                            capabilitiesSummary = "Wi-Fi IPP (Pemilih Sistem) • $host:$port",
                            supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                            defaultPaper = PaperSize.A4,
                        )
                        if (!pickedDeferred.isCompleted) pickedDeferred.complete(Unit)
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
            discoverMethod.invoke(manager, request, context.mainExecutor, listener)
            withTimeoutOrNull(12_000L) { pickedDeferred.await() }
            try { manager.stopServiceDiscovery(listener) } catch (_: Throwable) {}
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
                    try { manager.unregisterServiceInfoCallback(this) } catch (_: Throwable) {}
                }
                override fun onServiceLost() = Unit
                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            try {
                manager.registerServiceInfoCallback(serviceInfo, context.mainExecutor, callback)
            } catch (_: Throwable) {}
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

    private fun extractHostAddress(info: NsdServiceInfo): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hostAddrs = info.hostAddresses
            val ipv4 = hostAddrs.firstOrNull { !it.hostAddress.orEmpty().contains(":") }
            return (ipv4 ?: hostAddrs.firstOrNull())?.hostAddress
        }
        @Suppress("DEPRECATION")
        return info.host?.hostAddress
    }

    private fun extractResourcePath(info: NsdServiceInfo): String? {
        val rawBytes = info.attributes["rp"] ?: return null
        val rp = String(rawBytes, Charsets.UTF_8).trim()
        if (rp.isEmpty()) return null
        return if (rp.startsWith("/")) rp else "/$rp"
    }

    fun createManualWifiPrinter(host: String, port: Int = 631, name: String? = null): DiscoveredPrinter {
        val cleanHost = host.trim()
        val safePort = port.coerceIn(1, 65535)
        return DiscoveredPrinter(
            id = "wifi_ipp:$cleanHost:$safePort",
            displayName = name?.takeIf { it.isNotBlank() } ?: "Printer Wi-Fi ($cleanHost)",
            transport = PrinterTransport.WIFI_IPP,
            protocolFamily = PrinterProtocolFamily.IPP_DIRECT,
            wifiHost = cleanHost,
            wifiPort = safePort,
            ippResourcePath = "/ipp/print",
            capabilitiesSummary = "Wi-Fi IPP Manual • $cleanHost:$safePort",
            supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
            defaultPaper = PaperSize.A4,
        )
    }

    suspend fun sendIppHttpRequest(
        printer: DiscoveredPrinter,
        ippPayload: ByteArray,
    ): PrinterStatusReport = withContext(Dispatchers.IO) {
        val host = printer.wifiHost ?: throw IOException("Alamat IP printer Wi-Fi tidak tersedia.")
        val port = printer.wifiPort ?: 631
        val path = printer.ippResourcePath ?: "/ipp/print"

        val socket: Socket = if (printer.useTls || port == 443) {
            SSLSocketFactory.getDefault().createSocket()
        } else {
            Socket()
        }

        socket.use { sock ->
            sock.soTimeout = 15_000
            sock.connect(InetSocketAddress(host, port), 6_000)

            val header = buildString {
                append("POST $path HTTP/1.1\r\n")
                append("Host: $host:$port\r\n")
                append("Content-Type: application/ipp\r\n")
                append("Content-Length: ${ippPayload.size}\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.US_ASCII)

            val out = sock.getOutputStream()
            out.write(header)

            var offset = 0
            while (offset < ippPayload.size) {
                coroutineContext.ensureActive()
                val chunkLen = minOf(SOCKET_CHUNK_BYTES, ippPayload.size - offset)
                out.write(ippPayload, offset, chunkLen)
                offset += chunkLen
            }
            out.flush()

            val responseStream = sock.getInputStream()
            val responseBuf = ByteArrayOutputStream()
            val tmp = ByteArray(1024)
            while (true) {
                coroutineContext.ensureActive()
                val n = runCatching { responseStream.read(tmp) }.getOrDefault(-1)
                if (n <= 0) break
                responseBuf.write(tmp, 0, n)
                if (responseBuf.size() > 32 * 1024) break
            }

            parseIppHttpResponse(responseBuf.toByteArray())
        }
    }

    companion object {
        const val SERVICE_TYPE_IPP = "_ipp._tcp"
        const val SOCKET_CHUNK_BYTES = 16 * 1024

        fun parseIppHttpResponse(rawResponse: ByteArray): PrinterStatusReport {
            if (rawResponse.isEmpty()) {
                return PrinterStatusReport(
                    status = PrinterHardwareStatus.READY,
                    message = "Data IPP terkirim ke printer Wi-Fi.",
                )
            }
            val text = String(rawResponse, Charsets.ISO_8859_1)
            val headerEndIdx = text.indexOf("\r\n\r\n")
            val httpStatusLine = text.lineSequence().firstOrNull().orEmpty()

            if (headerEndIdx >= 0 && rawResponse.size >= headerEndIdx + 8) {
                val bodyStart = headerEndIdx + 4
                // IPP response header: [0..1] version, [2..3] status-code
                val ippStatusCode = ((rawResponse[bodyStart + 2].toInt() and 0xFF) shl 8) or
                    (rawResponse[bodyStart + 3].toInt() and 0xFF)
                val bodyLower = text.substring(bodyStart).lowercase()
                if (bodyLower.contains("media-needed") || bodyLower.contains("media-empty")) {
                    return PrinterStatusReport(
                        status = PrinterHardwareStatus.PAPER_OUT,
                        message = "Printer Wi-Fi melaporkan kertas habis (media-needed).",
                    )
                }
                if (bodyLower.contains("cover-open") || bodyLower.contains("door-open")) {
                    return PrinterStatusReport(
                        status = PrinterHardwareStatus.COVER_OPEN,
                        message = "Penutup printer Wi-Fi terbuka (cover-open).",
                    )
                }
                if (ippStatusCode in 0x0000..0x00FF) {
                    return PrinterStatusReport(
                        status = PrinterHardwareStatus.READY,
                        message = "Pekerjaan IPP diterima oleh printer Wi-Fi.",
                    )
                }
                if (ippStatusCode == 0x0507 || ippStatusCode == 0x0508) {
                    return PrinterStatusReport(
                        status = PrinterHardwareStatus.BUSY,
                        message = "Antrean printer Wi-Fi sedang penuh. Coba beberapa saat lagi.",
                    )
                }
                return PrinterStatusReport(
                    status = PrinterHardwareStatus.ERROR,
                    message = "Printer Wi-Fi mengembalikan kode status IPP 0x${ippStatusCode.toString(16)}.",
                )
            }

            return if (httpStatusLine.contains("200") || httpStatusLine.contains("100")) {
                PrinterStatusReport(
                    status = PrinterHardwareStatus.READY,
                    message = "Permintaan cetak HTTP/IPP diterima ($httpStatusLine).",
                )
            } else {
                PrinterStatusReport(
                    status = PrinterHardwareStatus.ERROR,
                    message = "Respons tidak terduga dari printer Wi-Fi: $httpStatusLine",
                )
            }
        }
    }
}
