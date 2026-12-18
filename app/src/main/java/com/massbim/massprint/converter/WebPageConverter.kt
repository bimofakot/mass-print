package com.massbim.massprint.converter

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.graphics.withSave
import androidx.webkit.WebViewCompat
import com.massbim.massprint.core.workspace.PaperSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.roundToInt

sealed interface WebConvertResult {
    data class Success(
        val pdfFile: File,
        val usedWebView: Boolean,
        val cleanReaderApplied: Boolean,
        val warningNote: String? = null,
    ) : WebConvertResult

    data class Error(val message: String) : WebConvertResult
}

object WebPageConverter {

    private const val WEBVIEW_LOAD_TIMEOUT_MS = 18_000L
    private const val A4_PT_WIDTH = 595
    private const val A4_PT_HEIGHT = 842
    private const val F4_PT_WIDTH = 609
    private const val F4_PT_HEIGHT = 935

    private val READER_CLEANUP_JS = """
        (function() {
            try {
                var selectors = ['nav','header','footer','aside','.sidebar','.ads','.ad','.advertisement','.popup','.modal','.cookie','.banner','[role="banner"]','[role="navigation"]'];
                selectors.forEach(function(sel) {
                    document.querySelectorAll(sel).forEach(function(el) {
                        if (el.tagName !== 'BODY' && el.innerText && el.innerText.length < 1800) {
                            el.style.display = 'none';
                        }
                    });
                });
                var main = document.querySelector('article, main, [role="main"], .post-content, .article-content');
                if (main && main.innerText && main.innerText.trim().length > 160) {
                    var wrapper = document.createElement('div');
                    wrapper.style.maxWidth = '720px';
                    wrapper.style.margin = '0 auto';
                    wrapper.style.padding = '16px';
                    wrapper.style.fontFamily = 'sans-serif';
                    wrapper.style.lineHeight = '1.55';
                    wrapper.style.color = '#111111';
                    wrapper.style.background = '#ffffff';
                    var titleEl = document.querySelector('h1');
                    if (titleEl && !main.contains(titleEl)) {
                        wrapper.appendChild(titleEl.cloneNode(true));
                    }
                    wrapper.appendChild(main.cloneNode(true));
                    document.body.innerHTML = '';
                    document.body.style.background = '#ffffff';
                    document.body.style.margin = '0';
                    document.body.appendChild(wrapper);
                } else {
                    document.body.style.background = '#ffffff';
                    document.body.style.color = '#111111';
                    document.body.style.maxWidth = '100%';
                }
            } catch (e) {}
            return 'ok';
        })();
    """.trimIndent()

    fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    suspend fun convertUrlToPdf(
        context: Context,
        rawUrl: String,
        outputPdfFile: File,
        cleanReaderMode: Boolean = true,
        paperSize: PaperSize = PaperSize.A4,
    ): WebConvertResult {
        val url = normalizeUrl(rawUrl)
        val webViewPkg = runCatching { WebViewCompat.getCurrentWebViewPackage(context) }.getOrNull()
        if (webViewPkg == null) {
            return renderFallbackTextToPdf(
                title = "Halaman Web ($url)",
                bodyText = "WebView sistem Android tidak tersedia atau sedang dinonaktifkan.\n\n" +
                    "Tautan sumber:\n$url\n\n" +
                    "Mode cadangan menampilkan ringkasan teks aman siap cetak. Perbarui Android System WebView di Play Store untuk menangkap tata letak halaman web secara penuh.",
                outputPdfFile = outputPdfFile,
                paperSize = paperSize,
                warningNote = "WebView sistem tidak ditemukan; memakai mode fallback teks.",
            )
        }

        return renderWithOffscreenWebView(
            context = context,
            urlToLoad = url,
            htmlContent = null,
            outputPdfFile = outputPdfFile,
            cleanReaderMode = cleanReaderMode,
            paperSize = paperSize,
        )
    }

    suspend fun convertHtmlToPdf(
        context: Context,
        title: String,
        htmlContent: String,
        outputPdfFile: File,
        paperSize: PaperSize = PaperSize.A4,
    ): WebConvertResult {
        val webViewPkg = runCatching { WebViewCompat.getCurrentWebViewPackage(context) }.getOrNull()
        if (webViewPkg == null) {
            val plain = extractPlainTextFromHtml(htmlContent)
            return renderFallbackTextToPdf(
                title = title,
                bodyText = plain,
                outputPdfFile = outputPdfFile,
                paperSize = paperSize,
                warningNote = "WebView tidak tersedia; menggunakan pengurai teks HTML dasar.",
            )
        }

        return renderWithOffscreenWebView(
            context = context,
            urlToLoad = null,
            htmlContent = htmlContent,
            outputPdfFile = outputPdfFile,
            cleanReaderMode = false,
            paperSize = paperSize,
        )
    }

    private suspend fun renderWithOffscreenWebView(
        context: Context,
        urlToLoad: String?,
        htmlContent: String?,
        outputPdfFile: File,
        cleanReaderMode: Boolean,
        paperSize: PaperSize,
    ): WebConvertResult {
        val pagePtW = if (paperSize == PaperSize.F4) F4_PT_WIDTH else A4_PT_WIDTH
        val pagePtH = if (paperSize == PaperSize.F4) F4_PT_HEIGHT else A4_PT_HEIGHT
        val renderWidthPx = (pagePtW * 1.35f).roundToInt() // ~804px logical CSS width
        val sliceHeightPx = (pagePtH * 1.35f).roundToInt()

        val result = withContext(Dispatchers.Main) {
            // Must be called BEFORE creating any WebView instance
            try { WebView.enableSlowWholeDocumentDraw() } catch (_: Throwable) {}

            val webView = runCatching { WebView(context.applicationContext) }.getOrElse { err ->
                return@withContext null to (err.localizedMessage ?: "Gagal menginisialisasi WebView.")
            }

            try {
                webView.setBackgroundColor(Color.WHITE)
                webView.settings.apply {
                    javaScriptEnabled = cleanReaderMode || urlToLoad != null
                    allowFileAccess = false
                    allowContentAccess = false
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    builtInZoomControls = false
                    displayZoomControls = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                }

                val loadError = awaitPageFinishedAndVisualState(
                    webView = webView,
                    urlToLoad = urlToLoad,
                    htmlContent = htmlContent,
                    cleanReaderMode = cleanReaderMode,
                    renderWidthPx = renderWidthPx,
                )

                if (loadError != null && htmlContent == null) {
                    return@withContext null to loadError
                }

                // Measure full document height and lay out offscreen
                val measuredContentPx = measureFullContentHeightPx(webView, renderWidthPx, sliceHeightPx)
                webView.measure(
                    View.MeasureSpec.makeMeasureSpec(renderWidthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(measuredContentPx, View.MeasureSpec.EXACTLY),
                )
                webView.layout(0, 0, renderWidthPx, measuredContentPx)

                // Draw page slices directly into PdfDocument.Page.canvas
                val pdfDocument = PdfDocument()
                try {
                    val scaleToPdf = pagePtW.toFloat() / renderWidthPx.toFloat()
                    val totalPages = ceil(measuredContentPx.toDouble() / sliceHeightPx.toDouble())
                        .toInt()
                        .coerceIn(1, 60)

                    for (pageIdx in 0 until totalPages) {
                        val sliceTop = pageIdx * sliceHeightPx
                        val pageInfo = PdfDocument.PageInfo.Builder(pagePtW, pagePtH, pageIdx + 1).create()
                        val page = pdfDocument.startPage(pageInfo)
                        page.canvas.withSave {
                            drawColor(Color.WHITE)
                            scale(scaleToPdf, scaleToPdf)
                            translate(0f, -sliceTop.toFloat())
                            webView.draw(this)
                        }
                        pdfDocument.finishPage(page)
                    }

                    withContext(Dispatchers.IO) {
                        outputPdfFile.parentFile?.mkdirs()
                        FileOutputStream(outputPdfFile).use { out ->
                            pdfDocument.writeTo(out)
                        }
                    }
                } finally {
                    pdfDocument.close()
                }
                outputPdfFile to null
            } finally {
                try {
                    webView.stopLoading()
                    webView.destroy()
                } catch (_: Throwable) {}
            }
        }

        val createdFile = result.first
        if (createdFile != null && createdFile.exists() && createdFile.length() > 0L) {
            return WebConvertResult.Success(
                pdfFile = createdFile,
                usedWebView = true,
                cleanReaderApplied = cleanReaderMode,
            )
        }

        val errorDetail = result.second ?: "Gagal memuat konten web."
        return if (htmlContent != null) {
            renderFallbackTextToPdf(
                title = "Dokumen",
                bodyText = extractPlainTextFromHtml(htmlContent),
                outputPdfFile = outputPdfFile,
                paperSize = paperSize,
                warningNote = errorDetail,
            )
        } else {
            WebConvertResult.Error(errorDetail)
        }
    }

    private suspend fun awaitPageFinishedAndVisualState(
        webView: WebView,
        urlToLoad: String?,
        htmlContent: String?,
        cleanReaderMode: Boolean,
        renderWidthPx: Int,
    ): String? {
        val outcome = withTimeoutOrNull(WEBVIEW_LOAD_TIMEOUT_MS) {
            suspendCancellableCoroutine<String?> { cont ->
                var completed = false
                var capturedError: String? = null

                fun finishOnce(err: String?) {
                    if (!completed && cont.isActive) {
                        completed = true
                        cont.resume(err)
                    }
                }

                webView.webViewClient = object : WebViewClient() {
                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        if (request?.isForMainFrame == true) {
                            capturedError = "Halaman gagal dimuat (${error?.description ?: "periksa koneksi internet"})."
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (completed) return
                        if (capturedError != null && urlToLoad != null) {
                            finishOnce(capturedError)
                            return
                        }
                        val afterCleanup = Runnable {
                            webView.measure(
                                View.MeasureSpec.makeMeasureSpec(renderWidthPx, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(renderWidthPx * 2, View.MeasureSpec.AT_MOST),
                            )
                            webView.layout(0, 0, renderWidthPx, webView.measuredHeight.coerceAtLeast(renderWidthPx))

                            WebViewCompat.postVisualStateCallback(
                                webView,
                                101L,
                                object : WebViewCompat.VisualStateCallback {
                                    override fun onComplete(requestId: Long) {
                                        finishOnce(null)
                                    }
                                },
                            )
                            // Safety post in case device WebView delays visual state callback
                            Handler(Looper.getMainLooper()).postDelayed({ finishOnce(null) }, 380L)
                        }

                        if (cleanReaderMode && urlToLoad != null) {
                            webView.evaluateJavascript(READER_CLEANUP_JS) {
                                afterCleanup.run()
                            }
                        } else {
                            afterCleanup.run()
                        }
                    }
                }

                if (htmlContent != null) {
                    webView.loadDataWithBaseURL(
                        "https://massprint.local/",
                        htmlContent,
                        "text/html",
                        "UTF-8",
                        null,
                    )
                } else if (urlToLoad != null) {
                    webView.loadUrl(urlToLoad)
                } else {
                    finishOnce("URL kosong.")
                }
            }
        }
        return outcome
    }

    private fun measureFullContentHeightPx(
        webView: WebView,
        widthPx: Int,
        minHeightPx: Int,
    ): Int {
        webView.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val measured = webView.measuredHeight
        @Suppress("DEPRECATION")
        val contentHeightScaled = (webView.contentHeight * webView.resources.displayMetrics.density).roundToInt()
        return maxOf(measured, contentHeightScaled, minHeightPx).coerceAtMost(minHeightPx * 60)
    }

    /**
     * Fallback HTML text parser -> StaticLayout Canvas on PdfDocument when WebView is unavailable/outdated.
     */
    suspend fun renderFallbackTextToPdf(
        title: String,
        bodyText: String,
        outputPdfFile: File,
        paperSize: PaperSize = PaperSize.A4,
        warningNote: String? = null,
    ): WebConvertResult = withContext(Dispatchers.IO) {
        runCatching {
            val pageW = if (paperSize == PaperSize.F4) F4_PT_WIDTH else A4_PT_WIDTH
            val pageH = if (paperSize == PaperSize.F4) F4_PT_HEIGHT else A4_PT_HEIGHT
            val margin = 42
            val contentW = pageW - margin * 2
            val contentH = pageH - margin * 2

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 14f
                isFakeBoldText = true
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 10.5f
            }

            val fullText = buildString {
                if (title.isNotBlank()) {
                    appendLine(title.trim())
                    appendLine()
                }
                append(bodyText.ifBlank { "Tidak ada teks yang dapat diekstrak." })
            }

            val layout = StaticLayout.Builder
                .obtain(fullText, 0, fullText.length, bodyPaint, contentW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(3f, 1.15f)
                .build()

            val pdf = PdfDocument()
            try {
                var lineIndex = 0
                var pageNumber = 1
                val totalLines = layout.lineCount.coerceAtLeast(1)

                while (lineIndex < totalLines && pageNumber <= 60) {
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNumber).create()
                    val page = pdf.startPage(pageInfo)
                    page.canvas.drawColor(Color.WHITE)

                    val startY = layout.getLineTop(lineIndex)
                    var endLine = lineIndex
                    while (endLine < totalLines) {
                        val bottomY = layout.getLineBottom(endLine) - startY
                        if (bottomY > contentH && endLine > lineIndex) break
                        endLine++
                    }

                    page.canvas.withSave {
                        translate(margin.toFloat(), margin.toFloat())
                        clipRect(0, 0, contentW, contentH)
                        translate(0f, -startY.toFloat())
                        layout.draw(this)
                    }

                    if (pageNumber == 1 && title.isNotBlank()) {
                        page.canvas.drawLine(
                            margin.toFloat(),
                            (margin - 8).toFloat(),
                            (pageW - margin).toFloat(),
                            (margin - 8).toFloat(),
                            titlePaint,
                        )
                    }
                    pdf.finishPage(page)
                    lineIndex = endLine
                    pageNumber++
                }

                outputPdfFile.parentFile?.mkdirs()
                FileOutputStream(outputPdfFile).use { out ->
                    pdf.writeTo(out)
                }
            } finally {
                pdf.close()
            }

            WebConvertResult.Success(
                pdfFile = outputPdfFile,
                usedWebView = false,
                cleanReaderApplied = true,
                warningNote = warningNote,
            )
        }.getOrElse { err ->
            WebConvertResult.Error(err.localizedMessage ?: "Gagal membuat PDF cadangan.")
        }
    }

    fun extractPlainTextFromHtml(html: String): String {
        val noScripts = html
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<head[\\s\\S]*?</head>", RegexOption.IGNORE_CASE), " ")
        val withBreaks = noScripts
            .replace(Regex("<(br|p|div|h1|h2|h3|h4|li|tr)[^>]*>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<td[^>]*>", RegexOption.IGNORE_CASE), " | ")
            .replace(Regex("<[^>]+>"), "")
        return decodeBasicEntities(withBreaks)
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun decodeBasicEntities(text: String): String {
        return text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
    }
}
