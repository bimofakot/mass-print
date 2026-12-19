package com.massbim.massprint.core.workspace

import androidx.compose.runtime.Immutable

enum class ChangelogCategory(val label: String) {
    FITUR_BARU("Fitur Baru"),
    PENINGKATAN("Peningkatan"),
    PERBAIKAN("Perbaikan"),
}

@Immutable
data class ChangelogItem(
    val category: ChangelogCategory,
    val title: String,
    val detail: String,
)

@Immutable
data class ChangelogRelease(
    val versionCode: Int,
    val versionName: String,
    val dateLabel: String,
    val headline: String,
    val summary: String,
    val items: List<ChangelogItem>,
)

/**
 * In-app changelog catalog synced 1:1 with CHANGELOG.md so users see what changed
 * on version upgrade without needing network access.
 */
object ChangelogCatalog {

    val latestRelease: ChangelogRelease
        get() = releases.first()

    fun shouldShowVersionGreeting(
        currentVersionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
        lastSeenVersionCode: Int,
    ): Boolean {
        return currentVersionCode > lastSeenVersionCode
    }

    val releases: List<ChangelogRelease> = listOf(
        ChangelogRelease(
            versionCode = 10000,
            versionName = "1.0.0",
            dateLabel = "19 Desember 2026",
            headline = "Rilis Stabil Publik v1.0.0 — Clean Code, Tuning R8 & Audit Keamanan",
            summary = "Rilis stabil perdana Mass Print dengan pembersihan dependensi dan resource tak terpakai, modularisasi antarmuka utama, tuning R8 ProGuard untuk ukuran APK ramping, aturan backup ramah privasi, serta audit manifest menyeluruh.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Tuning R8 ProGuard & Pembersihan Build",
                    detail = "Menghapus pustaka dan konfigurasi build yang tidak digunakan (graphics-shapes, konfigurasi androidTest kosong, resource XML tak terpakai) serta menyetel aturan R8 untuk CameraX, android-core, dan pemangkasan log debug di APK rilis.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Clean Code & Modularisasi Layar Utama",
                    detail = "Menghapus kode mati tersisa (DemoDocuments.createWebDocument, wrapper redundan LocalWorkspaceRepository) serta memecah modul ScanTabScreen, HomeHubScreen, dan MainActivity menjadi komponen ringkas.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PERBAIKAN,
                    title = "Audit Manifest, Privasi Backup & Izin Least-Privilege",
                    detail = "Menghapus skema file:// BROWSABLE pada ACTION_VIEW, mengecualikan folder sensitif history_docs/ dan cache driver dari backup cloud, serta menyelaraskan metadata rilis v1.0.0.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 1000,
            versionName = "0.10.0",
            dateLabel = "18 Desember 2026",
            headline = "Scanner Hardware Standar Universal (eSCL / AirScan) & Scan-lalu-Cetak",
            summary = "Rilis Tahap 10 yang menambahkan dukungan scanner hardware lintas merek berbasis protokol terbuka eSCL / AirScan melalui Wi-Fi maupun kabel USB OTG, langsung terhubung ke alur Scan-lalu-Cetak.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Scanner Wi-Fi AirScan (_uscan._tcp) & IP Manual",
                    detail = "Menemukan scanner dan printer multifungsi di Wi-Fi lokal melalui NsdManager System Picker / mDNS, membaca kemampuan kaca datar atau ADF (/eSCL/ScannerCapabilities), dan memilih DPI serta mode warna secara dinamis.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Dukungan Kabel IPP-over-USB (Class 7 / Protocol 4)",
                    detail = "Memindai dokumen langsung lewat kabel USB OTG pada perangkat multifungsi modern tanpa driver vendor tertutup, lengkap dengan izin USB Just-in-Time dan kontrol pembatalan job.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Alur Multi-Halaman ADF & Scan-lalu-Cetak Terpadu",
                    detail = "Mengambil banyak lembar dari ADF 1 Sisi / Bolak-Balik maupun PDF/JPEG hasil scanner ke DocumentWorkspace, menggabungkannya dengan halaman kamera HP, lalu langsung masuk ke Pratinjau & Cetak, Simpan PDF, atau Antrean Massal.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 900,
            versionName = "0.9.0",
            dateLabel = "18 Desember 2026",
            headline = "Koneksi Printer Universal Bersih & Penghapusan Mode Simulasi",
            summary = "Rilis Tahap 9 yang menghadirkan kartu koneksi universal Material 3 di Beranda, mengizinkan pratinjau bebas semua ukuran kertas secara offline, serta membersihkan kode mati dan seluruh sisa Mode Simulasi.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Kartu Koneksi Printer Universal (Empty State & Status Chip)",
                    detail = "Beranda kini menampilkan status USB OTG, Bluetooth, dan Wi-Fi secara jujur dengan tombol utama Cari & Hubungkan Printer, pintasan Panduan Sambung, serta tombol Putuskan saat printer tersambung.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Pratinjau & Uji Tata Letak Kertas Bebas Tanpa Printer",
                    detail = "Seluruh ukuran kertas (A4, F4, A6, Thermal 58 mm, Thermal 80 mm) tetap dapat diuji di Pratinjau maupun Antrean Massal meski belum ada printer terhubung, dan menekan Cetak langsung membuka pemilih printer fisik.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PERBAIKAN,
                    title = "Penghapusan Total Mode Simulasi & Pembersihan Codebase",
                    detail = "Menghapus sakelar dan profil simulasi dari seluruh alur cetak (termasuk MassPrintSystemService), merapikan kode mati, serta menuntaskan seluruh peringatan kompilasi Kotlin 2.5.0 dan Compose BOM 2026.12.00.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 800,
            versionName = "0.8.0",
            dateLabel = "18 Desember 2026",
            headline = "Tab Scan Kamera Pure Kotlin & Koreksi Perspektif Tanpa GMS",
            summary = "Rilis Tahap 8 yang mengaktifkan tab ke-4 Scan dengan pemindai kamera dokumen 100% Pure Kotlin tanpa Google Play Services, bebas OpenCV/NDK, dan ringan di perangkat spek rendah.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Tab Ke-4 Scan & Kamera CameraX (Just-in-Time CAMERA)",
                    detail = "Aktif di bilah navigasi bawah & samping dengan pratinjau CameraXViewfinder, tap-to-focus, kontrol lampu kilat, serta pilihan pindai foto dari Galeri apabila akses kamera ditolak.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Deteksi Tepi Sobel + Editor 4 Titik Sudut & Matrix Perspektif",
                    detail = "Deteksi tepi kertas langsung pada Y-plane downscaled (Sobel + Convex Hull + Ramer–Douglas–Peucker), dilengkapi editor 4 titik sudut manual yang mudah digeser dan perataan perspektif presisi via Matrix.setPolyToPoly.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Penjernih O(N) Bradley-Roth & Ekspor PDF Multi-Halaman",
                    detail = "Dilengkapi filter Dokumen Tegas B&W (Bradley & Roth Integral Image), Warna Cerah / Putihkan Latar, Abu-Abu, putar 90°, susun ulang banyak halaman, serta ekspor ke PDF siap Pratinjau/Cetak, Simpan PDF, atau Antrean Massal.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 700,
            versionName = "0.7.0",
            dateLabel = "18 Desember 2026",
            headline = "Cetak Massal (Antrean Multi-File) & Auto-Update GitHub Releases",
            summary = "Rilis Tahap 7 yang menghadirkan antrean cetak massal multi-file berurutan dengan kontrol per item serta pembaruan aplikasi otomatis resmi dari GitHub Releases berverifikasi SHA-256.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Cetak Massal (Batch Queue) & Penerima ACTION_SEND_MULTIPLE",
                    detail = "Pilih atau bagikan banyak PDF, dokumen Word/Excel, foto, atau label resi sekaligus untuk masuk ke antrean cetak berurutan dengan pengaturan kertas/salinan/warna per item, geser urutan, serta pembatalan per antrean atau seluruh antrean.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Auto-Update In-App Resmi (`GitHubAppUpdater`)",
                    detail = "Memeriksa rilis terbaru dari GitHub Releases dengan titik indikator Teal di bilah atas, unduhan APK langsung ke cacheDir/updates/ (bebas batas kuota DownloadManager Android 16), pemeriksaan integritas SHA-256, serta pemasangan aman lewat PackageInstaller.Session & FileProvider.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Proteksi Cache Antrean & Monitor Riwayat",
                    detail = "Berkas dokumen yang masih menunggu di antrean massal dilindungi otomatis agar tidak terhapus oleh pembersihan ruang kerja, disertai spanduk monitor antrean di layar Riwayat serta pintasan tambah antrean di Pratinjau & Studio Resi.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 601,
            versionName = "0.6.1",
            dateLabel = "17 Desember 2026",
            headline = "Integrasi android-core, Toolchain 2026 & Penyelarasan Package",
            summary = "Pembaruan pemeliharaan yang menstandarkan paket aplikasi ke com.massbim.massprint, memakai library bersama android-core:v0.1.0, dan menyelaraskan toolchain serta CI/CD.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Integrasi Library Bersama android-core:v0.1.0",
                    detail = "Pemulihan crash (CrashRecoveryManager) kini dipasok terpusat melalui com.github.bimofakot:android-core:v0.1.0 via JitPack.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Standarisasi Package & Application ID",
                    detail = "Menyelaraskan namespace, package Kotlin, action internal, dan applicationId menjadi com.massbim.massprint.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Penyelarasan Toolchain & CI/CD",
                    detail = "Pembaruan ke Gradle 9.9.4, AGP 9.5.3, Kotlin 2.5.0, minSdk 26, targetSdk/compileSdk 37, serta pemisahan workflow CI dan Rilis APK.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 600,
            versionName = "0.6.0",
            dateLabel = "16 Desember 2026",
            headline = "Pengaturan 5 Kelompok, Panduan OEM, Apa yang Baru & Lapor Bug",
            summary = "Rilis Tahap 6 yang menyempurnakan kendali pengaturan persisten, pintasan kompatibilitas HP berbagai merek, catatan rilis interaktif, dan laporan masalah langsung.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Pengaturan 5 Kelompok & Penyimpanan JSON Atomik",
                    detail = "Seluruh pengaturan Cetak Bawaan, Printer & Driver Offline, Tampilan/Lansia, Pembaruan, serta Bantuan kini tersimpan aman di filesDir/settings.json.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "OemQuirkManager & Bantuan 3 Langkah Canvas",
                    detail = "Deteksi otomatis merek HP untuk pintasan OTG (OPPO/Vivo/Realme/OnePlus/iQOO), panduan baterai & install Xiaomi/Redmi/POCO, info jeda USB 150 ms Samsung, serta diagnostik teknis siap salin.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "In-App Changelog (Apa yang Baru)",
                    detail = "Layar timeline riwayat pembaruan dengan lencana kategori berwarna dan sapaan otomatis 1× setiap kali versi aplikasi meningkat.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Lapor Masalah & Pemulihan Crash Otomatis",
                    detail = "Kirim laporan ke report.massbim.my.id lengkap dengan chip template, validasi 10 kata + jeda 60 detik, lampiran hingga 3 foto terkompresi (<= 500 KB), fallback email bimo@massbim.my.id, serta penangkap crash terakhir.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 500,
            versionName = "0.5.0",
            dateLabel = "16 Desember 2026",
            headline = "Driver On-Demand GitHub CDN & Layanan Cetak Sistem Android",
            summary = "Cetak langsung dari WhatsApp, Chrome, atau Galeri melalui menu Cetak bawaan Android serta unduh profil driver terverifikasi SHA-256 saat dibutuhkan.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Repositori Driver On-Demand (SHA-256)",
                    detail = "Memeriksa cache offline lebih dulu lalu mengunduh profil printer (< 200 KB) dari GitHub CDN dengan pencocokan VID:PID → MFG+MDL → CMD dan fallback generik saat offline.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Android System PrintService (MassPrintSystemService)",
                    detail = "Printer aktif muncul langsung di dialog Cetak sistem Android dengan dukungan kertas F4, A4, A6, dan Thermal 58/80 mm.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "UX Progres Driver & Laporkan Printer",
                    detail = "Menambahkan indikator LoadingIndicator Material 3 dan dialog cepat salin diagnostik atau lapor printer yang belum terbaca.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 400,
            versionName = "0.4.0",
            dateLabel = "16 Desember 2026",
            headline = "Mesin Cetak Hardware Universal (USB, Bluetooth & Wi-Fi)",
            summary = "Dukungan nyata printer fisik USB OTG Class 7, Bluetooth Dual Stack (SPP & BLE), dan Wi-Fi IPP murni Kotlin tanpa pop-up izin saat startup.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "5 Jalur Protokol Pure Kotlin",
                    detail = "Mendukung IPP-over-USB/Wi-Fi, Epson ESC/P2 & ESC/P-R, Canon IVEC/BJL, HP PCL / Brother / Samsung SPL, serta ESC/POS & TSPL dengan Floyd-Steinberg 1-bit Dithering.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Klaim Eksklusif USB Class 7 & WakeLock Aman",
                    detail = "Antarmuka scanner multifungsi tidak diganggu, jeda stabilisasi 150 ms untuk Samsung, serta status cetak 3 tahap jujur dengan tombol Batalkan Cetak.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PERBAIKAN,
                    title = "Izin Just-in-Time API 24–37",
                    detail = "Izin USB, Bluetooth, Nearby Wi-Fi, dan Notifikasi hanya diminta tepat saat fitur tersebut digunakan.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 300,
            versionName = "0.3.0",
            dateLabel = "16 Desember 2026",
            headline = "Studio Alat Cetak Praktis & Riwayat Persisten",
            summary = "Hadir dengan Studio KTP bolak-balik, Pas Foto otomatis, Potong Label Resi Marketplace, Cek Nozzle CMYK, serta Cetak Ulang dari riwayat.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "4 Alat Studio Cetak Murni Kotlin",
                    detail = "Cetak KTP 85,6×53,98 mm, Pas Foto (2×3, 3×4, 4×6 cm), Auto-Trim Resi ke A6/4-in-1 A4, dan Pola Cek Nozzle CMYK.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Riwayat Persisten Atomik & Uji Halaman 1",
                    detail = "Riwayat tersimpan aman di filesDir/history.json beserta opsi Coba Halaman 1 Dulu dan ketahanan state saat layar diputar.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 2,
            versionName = "0.2.0",
            dateLabel = "13 Desember 2026",
            headline = "Ruang Kerja Dokumen, Render Strip < 15 MB & Konverter Multi-Format",
            summary = "Pembaca PDF terkunci, pemroses foto EXIF + Putihkan Latar, pengonversi Web, serta pengurai .docx/.xlsx murni Kotlin.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Mesin Banded Strip Rendering 256 px",
                    detail = "Menjaga penggunaan RAM di bawah 15 MB saat merender PDF maupun foto beresolusi tinggi.",
                ),
                ChangelogItem(
                    category = ChangelogCategory.PENINGKATAN,
                    title = "Penerima Kiriman File (WhatsApp, Galeri, File Manager)",
                    detail = "Mendukung ACTION_SEND, ACTION_SEND_MULTIPLE, dan ACTION_VIEW dengan salin stream latar belakang instan.",
                ),
            ),
        ),
        ChangelogRelease(
            versionCode = 1,
            versionName = "0.1.0",
            dateLabel = "13 Desember 2026",
            headline = "Fondasi Antarmuka Ink & Paper Studio & Mode Simulasi",
            summary = "Rilis perdana dengan Pratinjau interaktif A4/F4/A6/Thermal, Smart Guard F4, Manual Duplex, dan Mode Ramah Lansia.",
            items = listOf(
                ChangelogItem(
                    category = ChangelogCategory.FITUR_BARU,
                    title = "Smart Guard F4 & Pratinjau Kertas Presisi",
                    detail = "Menjaga rasio F4 (215 × 330 mm) agar tanda tangan surat dinas tidak terpotong serta menyediakan Mode Lansia 1,22×.",
                ),
            ),
        ),
    )
}
