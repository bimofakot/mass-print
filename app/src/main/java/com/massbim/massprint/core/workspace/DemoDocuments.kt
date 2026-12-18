package com.massbim.massprint.core.workspace

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.util.UUID

object DemoDocuments {

    val suratDinasF4 = PrintDocument(
        id = "demo_surat_f4",
        title = "Surat Pernyataan Domisili (F4)",
        sourceType = DocumentSourceType.DOCUMENT,
        nativePaperSize = PaperSize.F4,
        sourceLabel = "Demo F4 • 3 Halaman",
        pages = listOf(
            PrintPage(
                pageNumber = 1,
                heading = "SURAT PERNYATAAN DOMISILI USAHA",
                subtitle = "Format Resmi Folio / F4 (215 × 330 mm) — Halaman 1",
                hasF4TallLayout = true,
                bodyLines = listOf(
                    "Nomor: 421/MP-IND/XII/2026",
                    "Lampiran: 2 (Dua) Berkas Pendukung",
                    "Perihal: Verifikasi Alamat Operasional & Arsip Cetak",
                    "Saya yang bertanda tangan di bawah ini menyatakan bahwa seluruh data usaha yang tercantum pada halaman F4 ini adalah benar dan dapat dipertanggungjawabkan.",
                    "Bagian bawah dokumen F4 ini berisi kolom tanda tangan bermeterai yang akan terpotong apabila dicetak memakai ukuran kertas A4 standar.",
                    "Gunakan Smart Guard untuk menyesuaikan ukuran kertas otomatis ke F4 (215 × 330 mm).",
                ),
            ),
            PrintPage(
                pageNumber = 2,
                heading = "LAMPIRAN I — RINCIAN INVENTARIS STUDIO",
                subtitle = "Format Resmi Folio / F4 — Halaman 2",
                hasF4TallLayout = true,
                bodyLines = listOf(
                    "1. Unit Printer Inkjet Warna — Status Siap",
                    "2. Kertas Folio F4 75 gsm — Stok 2 Rim",
                    "3. Kertas A4 HVS 80 gsm — Stok 4 Rim",
                    "4. Printer Struk Thermal 58 mm — Mode Kasir",
                    "Catatan Teknis: Margin bawah 18 mm dipertahankan penuh pada profil F4 agar tabel ringkasan dan paraf pemeriksa tetap utuh.",
                ),
            ),
            PrintPage(
                pageNumber = 3,
                heading = "LAMPIRAN II — LEMBAR PENGESAHAN",
                subtitle = "Format Resmi Folio / F4 — Halaman 3",
                hasF4TallLayout = true,
                bodyLines = listOf(
                    "Disetujui oleh Kepala Bagian Administrasi dan Pengawas Lapangan.",
                    "Tanggal Penetapan: 13 Desember 2026",
                    "Tip Cetak Bolak-Balik: Aktifkan Panduan Bolak-Balik Manual pada Pengaturan Lanjutan untuk mencetak halaman ganjil (1, 3) lalu membalik tumpukan ke halaman genap (2).",
                ),
            ),
        ),
    )

    val invoiceA4 = PrintDocument(
        id = "demo_invoice_a4",
        title = "Invoice Proyek Nusantara (A4)",
        sourceType = DocumentSourceType.DOCUMENT,
        nativePaperSize = PaperSize.A4,
        sourceLabel = "Demo A4 • 2 Halaman",
        pages = listOf(
            PrintPage(
                pageNumber = 1,
                heading = "INVOICE #INV-2026-1208",
                subtitle = "Ukuran Standar A4 (210 × 297 mm) — Halaman 1",
                bodyLines = listOf(
                    "Kepada Yth: Studio Desain Arsitektur Sentosa",
                    "Tanggal Terbit: 13 Desember 2026 • Jatuh Tempo: 20 Desember 2026",
                    "Paket Cetak Katalog Produk (120 eks) — Rp 1.850.000",
                    "Jilid Spiral Kawat & Laminasi Doff — Rp 420.000",
                    "Total Tagihan: Rp 2.270.000 (Sudah termasuk PPN 11%)",
                ),
            ),
            PrintPage(
                pageNumber = 2,
                heading = "SYARAT PEMBAYARAN & PENGIRIMAN",
                subtitle = "Ukuran Standar A4 — Halaman 2",
                bodyLines = listOf(
                    "Pembayaran dapat ditransfer melalui rekening operasional terverifikasi.",
                    "Barang dikirim menggunakan kurir terbungkus plastik pelindung anti-air.",
                    "Terima kasih telah mempercayakan kebutuhan cetak Anda bersama kami.",
                ),
            ),
        ),
    )

    val foto4x6 = PrintDocument(
        id = "demo_foto_a6",
        title = "Foto Kenangan Studio (A6)",
        sourceType = DocumentSourceType.PHOTO,
        nativePaperSize = PaperSize.A6,
        sourceLabel = "Demo Foto • A6 / 4×6",
        pages = listOf(
            PrintPage(
                pageNumber = 1,
                heading = "Potret Senja Dermaga",
                subtitle = "Rekomendasi Kualitas: Foto Tajam",
                isPhoto = true,
                photoPaletteIndex = 0,
                bodyLines = listOf("Resolusi 300 DPI • Profil Warna sRGB"),
            ),
            PrintPage(
                pageNumber = 2,
                heading = "Arsitektur Kaca & Langit",
                subtitle = "Rekomendasi Kualitas: Foto Tajam",
                isPhoto = true,
                photoPaletteIndex = 1,
                bodyLines = listOf("Resolusi 300 DPI • Kertas Glossy A6"),
            ),
        ),
    )

    val strukThermal58 = PrintDocument(
        id = "demo_thermal_58",
        title = "Struk Pembelian Kasir (58mm)",
        sourceType = DocumentSourceType.DOCUMENT,
        nativePaperSize = PaperSize.THERMAL_58,
        sourceLabel = "Demo Thermal • 58 mm",
        pages = listOf(
            PrintPage(
                pageNumber = 1,
                heading = "KEDAI KOPI HARMONI",
                subtitle = "Jl. Merdeka No. 18 • 13/12/2026 09:42",
                bodyLines = listOf(
                    "2x Kopi Susu Gula Aren   Rp 44.000",
                    "1x Roti Bakar Cokelat    Rp 18.000",
                    "--------------------------------",
                    "TOTAL BAYAR              Rp 62.000",
                    "Tunai                    Rp 100.000",
                    "Kembali                  Rp 38.000",
                    "Terima kasih atas kunjungan Anda!",
                ),
            ),
        ),
    )

    val allDemoPresets: List<PrintDocument> = listOf(
        suratDinasF4,
        invoiceA4,
        foto4x6,
        strukThermal58,
    )

    fun findById(id: String?): PrintDocument? = allDemoPresets.firstOrNull { it.id == id }

    fun createWebDocument(rawUrl: String): PrintDocument {
        val normalized = rawUrl.trim().let { input ->
            if (input.startsWith("http://") || input.startsWith("https://")) input else "https://$input"
        }
        val cleanHost = normalized
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .ifBlank { "berita.massprint.id" }

        return PrintDocument(
            id = "web_${UUID.randomUUID().toString().take(8)}",
            title = "Halaman Web: $cleanHost",
            sourceType = DocumentSourceType.WEB,
            nativePaperSize = PaperSize.A4,
            isDemo = true,
            sourceLabel = normalized,
            pages = listOf(
                PrintPage(
                    pageNumber = 1,
                    heading = "Tangkapan Cetak: $cleanHost",
                    subtitle = "URL Sumber: $normalized",
                    bodyLines = listOf(
                        "Mode Reader Bersih: Iklan, popup, dan bilah navigasi situs otomatis disingkirkan agar hemat tinta.",
                        "Ringkasan Artikel Halaman Web:",
                        "Panduan tata letak halaman web memastikan tabel jadwal, resep, atau tiket digital tercetak utuh sesuai lebar kertas A4 tanpa terpotong di sisi kanan.",
                        "Anda dapat mengaktifkan 'Putihkan Latar' atau 'Gabung 2-in-1' untuk menghemat pemakaian kertas.",
                    ),
                ),
                PrintPage(
                    pageNumber = 2,
                    heading = "LAMPIRAN HALAMAN WEB — BAGIAN 2",
                    subtitle = "Lanjutan dari $cleanHost",
                    bodyLines = listOf(
                        "Tautan referensi dan catatan kaki halaman web disusun rapi di halaman kedua.",
                        "Diambil oleh Mass Print Web Capture (Mode Reader Bersih).",
                    ),
                ),
            ),
        )
    }

    fun createFromDeviceUri(
        context: Context,
        uri: Uri,
        sourceType: DocumentSourceType,
    ): PrintDocument {
        val resolver = context.contentResolver
        var fileName = if (sourceType == DocumentSourceType.PHOTO) "Foto Pilihan" else "Dokumen Pilihan"
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                    }
                }
            }
        } catch (_: Throwable) {}

        var isTallF4 = false
        var resolutionText = "Berkas lokal perangkat"
        if (sourceType == DocumentSourceType.PHOTO) {
            try {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
                if (opts.outWidth > 0 && opts.outHeight > 0) {
                    val ratio = opts.outHeight.toFloat() / opts.outWidth.toFloat()
                    isTallF4 = ratio > 1.48f
                    resolutionText = "Resolusi asli ${opts.outWidth} × ${opts.outHeight} px"
                }
            } catch (_: Throwable) {}
        } else {
            isTallF4 = fileName.contains("f4", ignoreCase = true) ||
                fileName.contains("folio", ignoreCase = true)
        }

        val nativePaper = when {
            isTallF4 -> PaperSize.F4
            sourceType == DocumentSourceType.PHOTO -> PaperSize.A6
            else -> PaperSize.A4
        }

        return PrintDocument(
            id = "local_${UUID.randomUUID().toString().take(8)}",
            title = fileName,
            sourceType = sourceType,
            nativePaperSize = nativePaper,
            isDemo = false,
            sourceLabel = "Berkas Perangkat",
            pages = listOf(
                PrintPage(
                    pageNumber = 1,
                    heading = fileName,
                    subtitle = resolutionText,
                    isPhoto = sourceType == DocumentSourceType.PHOTO,
                    hasF4TallLayout = isTallF4,
                    localUriString = uri.toString(),
                    bodyLines = listOf(
                        "Berkas berhasil dimuat dari penyimpanan perangkat melalui pemilih sistem Android yang aman.",
                        "Rasio kertas terdeteksi: ${nativePaper.displayName} (${nativePaper.dimensionsLabel}).",
                        "Siap disesuaikan dengan mode warna, jumlah salinan, dan filter visual sebelum dicetak.",
                    ),
                ),
            ),
        )
    }
}
