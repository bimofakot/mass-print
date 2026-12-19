# Catatan Perubahan (Changelog)

Seluruh perubahan penting pada proyek **Mass Print** (`com.massbim.massprint`) didokumentasikan di berkas ini.

Format penulisan mengikuti standar [Keep a Changelog](https://keepachangelog.com/id-ID/1.1.0/) dan penomoran versi mengacu pada [Semantic Versioning](https://semver.org/lang/id/).

## [Belum Dirilis]

### Direncanakan
- Penambahan profil driver printer baru secara berkala di `drivers/profiles/` berdasarkan laporan komunitas.

---

## [1.0.0] - 2026-12-19

Rilis stabil publik perdana **Mass Print v1.0.0** (`versionCode = 10000`) yang menuntaskan pembersihan *dead code* dan dependensi build, modularisasi komponen antarmuka, tuning R8, penguatan aturan backup privasi, serta audit penuh `AndroidManifest.xml`.

### Ditambahkan
- **Aturan Backup Ramah Privasi (`backup_rules.xml` & `data_extraction_rules.xml`):** Mengecualikan arsip dokumen sensitif `filesDir/history_docs/` dan cache `filesDir/drivers/` dari backup cloud/transfer perangkat sementara `settings.json` tetap terjaga.
- **Tuning R8 (`app/proguard-rules.pro`):** Aturan eksplisit untuk `Camera2Config$DefaultProvider`, `com.massbim.core.common.crash`, serta pemangkasan `Log.v`/`Log.d`/`Log.i` pada build rilis.

### Diubah
- **Modularisasi *Clean Code*:** Memecah berkas berukuran besar (`ScanTabScreen`, `HomeHubScreen`, dan `MainActivity`) menjadi sub-modul terfokus (`CameraScannerViewfinderStage`, `ScanReviewPagesStage`, `HomeHubComponents`, `MassPrintAppShell`, dan `AppShellOverlays`) agar tetap ringkas dan mudah dirawat.
- **Audit `AndroidManifest.xml`:** Mempersempit intent filter `ACTION_VIEW` hanya ke skema `content://` tanpa kategori `BROWSABLE` maupun `file://`.
- **Sinkronisasi Metadata Rilis:** Pembaruan versi ke `1.0.0` (`versionCode = 10000`) pada `app/build.gradle.kts`, `AppVersionInfo`, `ChangelogCatalog`, `version.json`, `metadata.json`, `ROADMAP.md`, dan `README.md`.

### Dihapus
- **Pembersihan Build & Resource:** Menghapus dependensi `androidx.graphics:graphics-shapes`, konfigurasi `androidTestImplementation`/`ui-test-manifest` kosong, properti sisa `googleServices.missing.passthrough`, serta entri tak terpakai di `colors.xml` dan `strings.xml`.
- **Pembersihan *Dead Code*:** Menghapus `DemoDocuments.createWebDocument`, wrapper redundan `LocalWorkspaceRepository`, typealias `AppPreferencesState`, dan properti transisi `AppTab.enabledInCurrentPhase`.

---

## [0.10.0] - 2026-12-18

Rilis **Tahap 10** yang menghadirkan **Scanner Hardware Standar Universal (`eSCL / AirScan`)** melalui Wi-Fi (`_uscan._tcp`) maupun kabel USB OTG (`IPP-over-USB Class 7 / Protocol 4`), serta menghubungkannya langsung ke alur **Scan-lalu-Cetak** multi-halaman.

### Ditambahkan
- **Protokol & Transport eSCL / AirScan (`EsclModelsAndXml`, `EsclHardwareTransport`, `EsclScannerManager`):**
  - Penemuan scanner Wi-Fi lokal berbasis `NsdManager` System Picker (`FLAG_SHOW_PICKER`) dan fallback mDNS `_uscan._tcp`, ditambah dialog **Input IP** manual untuk koneksi LAN langsung.
  - Dukungan kabel USB OTG via antarmuka **IPP-over-USB (`Class 7 / SubClass 1 / Protocol 4`)** melalui `UsbManager` dengan klaim antarmuka selektif dan pemantauan pasang/cabut USB otomatis.
  - Negosiasi kemampuan (`GET /eSCL/ScannerCapabilities`), pembacaan status (`GET /eSCL/ScannerStatus`), pembuatan pekerjaan (`POST /eSCL/ScanJobs`), pengambilan multi-halaman (`GET <jobLocation>/NextDocument` untuk `image/jpeg`, `image/png`, maupun rasterisasi `application/pdf` via `PdfStripSource`), serta pembatalan bersih (`DELETE <jobLocation>`).
- **Antarmuka Pemindai Hardware di Tab Scan (`HardwareScannerStage` + `ScanTabScreen`):**
  - Pemilih mode **`Kamera HP`** dan **`Scanner eSCL`** di bagian atas Tab Scan (tetap dapat diakses penuh meski pengguna tidak memberikan izin kamera).
  - Kontrol sumber dokumen dinamis (**Kaca Datar**, **ADF 1 Sisi**, **ADF Bolak-Balik**), mode warna (**Berwarna**, **Abu-abu**, **Hitam-Putih**), resolusi **DPI**, dan ukuran kertas target (**A4**, **F4**, **A6**).
- **Alur *Scan-lalu-Cetak* Multi-Halaman:** Halaman dari scanner hardware otomatis tersimpan di `DocumentWorkspace` ke daftar halaman terpadu `ScanReviewPagesStage`, dapat digabung bersama hasil CameraX atau Galeri, disusun ulang, diekspor menjadi PDF lokal, lalu langsung dikirim ke **Pratinjau & Cetak**, **Simpan PDF**, atau **+ Massal**.
- **Pengujian Unit & Robolectric (`EsclScannerTest`):** Verifikasi parser XML `ScannerCapabilities` & `ScannerStatus`, pembangun `ScanSettings` dengan batas 1/300 inci Platen/ADF, dekoder HTTP/1.1 (`Content-Length` & `Transfer-Encoding: chunked`), penarikan multi-halaman ADF hingga `404 Not Found` ke PDF `DocumentWorkspace`, serta pencocokan antarmuka USB `Class 7 / SubClass 1 / Protocol 4`.

### Diperbarui
- Pembaruan versi aplikasi ke `0.10.0` (`versionCode = 1000`) di `app/build.gradle.kts`, `AppVersionInfo`, `ChangelogCatalog`, `version.json`, `ROADMAP.md`, dan `README.md`.

---

## [0.9.0] - 2026-12-18

Rilis **Tahap 9** yang menghapus total Mode Simulasi, menghadirkan **Kartu Koneksi Printer Universal (Material 3)**, membuka pratinjau tata letak seluruh kertas secara bebas tanpa printer terhubung, serta menuntaskan pembersihan *dead code* dan peringatan kompilasi Kotlin `2.5.0`.

### Ditambahkan
- **Kartu Koneksi Universal (`UniversalPrinterConnectionCard` di `HomeHubScreen`):**
  - **Empty State koneksi universal** (*"Siap Mencetak — Hubungkan Printer"*) dengan tiga chip status cepat (`USB OTG`, `Bluetooth`, `Wi-Fi`), tombol utama **"Cari & Hubungkan Printer"** menuju pemilih terpusat `HardwarePrinterPickerSheet`, serta pintasan **"Panduan"** ke layar Bantuan & Diagnostik.
  - **Connected State** menampilkan nama printer aktif, lencana transport & keluarga protokol, chip ukuran kertas bawaan, serta tombol **"Ganti Printer"**, **"Putuskan"**, dan **"Panduan Sambung Printer"**.
- **Pemilih Printer Terpusat (`HardwarePrinterPickerSheet` di `MainActivity`):** Pemilih printer fisik kini dikelola terpusat sehingga dapat dipanggil langsung dari Beranda, Pratinjau, maupun Antrean Cetak Massal.

### Diubah
- **Pratinjau & Antrean Bebas Uji Kertas Tanpa Printer:** Layar **Pratinjau** dan **Antrean Cetak Massal** tetap mengizinkan pengujian bebas untuk semua 5 ukuran kertas (**A4**, **F4**, **A6**, **Thermal 58 mm**, **Thermal 80 mm**) saat belum ada printer fisik tersambung; menekan tombol **Cetak** tanpa printer aktif akan menampilkan spanduk petunjuk dan membuka pemilih printer fisik.
- **Layanan Cetak Sistem (`MassPrintSystemService`):** Mempublikasikan murni printer fisik USB OTG, Bluetooth, atau Wi-Fi aktif serta menolak bersih pekerjaan cetak bila tidak ada printer fisik tersedia.
- **Kompatibilitas Pengaturan Lama (`SettingsRepository`):** Berkas `filesDir/settings.json` lama yang masih memiliki kunci `simulationEnabled` atau `selectedPrinter` tetap dimuat aman tanpa error.

### Dihapus
- **Penghapusan Total Mode Simulasi:** Menghapus `enum class PrinterProfile` (`EPSON_L350_SIM`, `THERMAL_58_SIM`), `PrinterTransport.SIMULATION`, `PrinterProtocolFamily.SIMULATION`, `simulationEnabled`, sakelar simulasi Beranda/Pemilih Printer, jalur cetak simulasi di `PreviewViewModel`/`BatchPrintQueueManager`/`MassPrintSystemService`, dan seluruh teks contoh yang terpatok pada 1 model printer.
- **Clean Code & Zero Warning:** Membersihkan kode mati, penamaan internal simulasi (`DemoPhotoArtworkCanvas`), serta menuntaskan *warning* kompilasi Kotlin `2.5.0` dan Compose BOM `2026.12.00`.

### Diperbarui
- Pembaruan versi aplikasi ke `0.9.0` (`versionCode = 900`) di `app/build.gradle.kts`, `AppVersionInfo`, `ChangelogCatalog`, `version.json`, `ROADMAP.md`, dan `README.md`.

---

## [0.8.0] - 2026-12-18

Rilis **Tahap 8** yang mengaktifkan tab ke-4 **Scan** dengan **Pemindai Kamera Dokumen 100% Pure Kotlin**, bebas Google Play Services (**GMS-free**), tanpa OpenCV/NDK, dan ringan di ponsel spek rendah.

### Ditambahkan
- **Tab Ke-4 `Scan` & Kamera CameraX (`ScanTabScreen` + `ScanViewModel`):**
  - Mengaktifkan `AppTab.SCAN` pada bilah navigasi bawah & samping adaptif dengan tetap menjaga nama ringkas aplikasi **`Mass Print`**.
  - Memakai Jetpack **CameraX** (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-compose`) beserta izin runtime `CAMERA` secara *just-in-time* (nol pop-up izin saat startup), dukungan **Tap-to-Focus** (`CameraXViewfinder` + `MutableCoordinateTransformer` + `FocusMeteringAction`), **Lampu Kilat/Torch**, serta jalur alternatif memindai foto dari Galeri (`PickVisualMedia`).
- **Mesin Deteksi Kertas, Koreksi Perspektif & Filter Dokumen (`ScanDocumentAlgorithms` + `QuadCropEditor`):**
  - Deteksi batas kertas *real-time* ringan pada `Y-plane` *downscaled* memakai operator gradien **Sobel 3×3**, penyisiran 4 sisi tepi, *Andrew's Monotone Chain Convex Hull*, dan penyederhanaan poligon **Ramer–Douglas–Peucker** menjadi 4 sudut dokumen.
  - **Editor 4 Titik Sudut Interaktif (`QuadCropEditor`):** Memungkinkan pengguna menggeser sudut secara manual dengan *scrim EvenOdd* dan garis bantu sepertiga, lalu meratakan perspektif secara presisi via `android.graphics.Matrix.setPolyToPoly(..., 4)`.
  - **Penjernihan O(N) & Rotasi:** Algoritma **Bradley & Roth Integral Image Adaptive Thresholding** berbasis `LongArray`/`IntArray` untuk teks dokumen tajam meski pencahayaan miring/berbayang, dipadukan dengan mode **Warna Cerah** (*Putihkan Latar*), **Abu-Abu**, **Asli**, serta tombol **Putar 90°**.
- **Ekspor PDF Multi-Halaman (`ScanPdfExporter`):** Menyusun kumpulan halaman hasil pindai (geser urutan, ubah crop/filter ulang, pilih kertas **A4 / F4 / A6**) langsung menjadi berkas PDF lokal via `android.graphics.pdf.PdfDocument` di `DocumentWorkspace` untuk **Buat PDF & Pratinjau Cetak**, **Simpan PDF** (`CreateDocument`), atau **+ Massal** (Batch Queue).
- **Pengujian Unit & Robolectric (`ScanDocumentTest`):** Verifikasi detektor tepi kertas Sobel + Ramer–Douglas–Peucker, perataan perspektif `Matrix.setPolyToPoly`, ketahanan thresholding Bradley & Roth pada pencahayaan tidak merata, rotasi 90°, penyusunan PDF multi-halaman F4/A4/A6, aktivasi 4 tab navigasi, serta kepatuhan izin kamera *just-in-time*.

### Diperbarui
- Pembaruan versi aplikasi ke `0.8.0` (`versionCode = 800`) di `app/build.gradle.kts`, `AppVersionInfo`, `ChangelogCatalog`, `version.json`, `ROADMAP.md`, dan `README.md`.

---

## [0.7.0] - 2026-12-18

Rilis **Tahap 7** yang menghadirkan **Cetak Massal (Batch Print Queue)** untuk mencetak banyak dokumen, foto, dan label resi secara berurutan, serta **Auto-Update In-App Resmi (`GitHubAppUpdater`)** langsung dari GitHub Releases dengan verifikasi **SHA-256**.

### Ditambahkan
- **Mesin & Layar Cetak Massal (`BatchPrintQueueManager` + `BatchQueueScreen`):**
  - Mendukung antrean campuran PDF, dokumen `.docx`/`.xlsx`, foto (`PickMultipleVisualMedia`), `OpenMultipleDocuments`, serta kiriman banyak berkas langsung via `ACTION_SEND_MULTIPLE` agar masuk sebagai item antrean individual.
  - Kontrol per item sebelum dan selama antrean berjalan: ubah ukuran kertas, mode warna, jumlah salinan, geser urutan naik/turun, pratinjau item, antrekan ulang item gagal/dibatalkan, pembatalan per item (termasuk item yang sedang `PRINTING` lalu otomatis lanjut ke antrean berikutnya), serta **Batalkan Semua Antrean**.
  - Menjaga layar tetap menyala (`keepScreenOn`) selama pencetakan massal aktif, meminta izin `POST_NOTIFICATIONS` secara *just-in-time* untuk printer fisik, serta mencatat setiap item berhasil ke `HistoryRepository`.
  - Pintasan cepat antrean di **Beranda**, menu `SplitButton` **Pratinjau**, tombol tambah ke antrean di **Studio Resi**, spanduk monitor aktif di **Riwayat**, serta proteksi cache `DocumentWorkspace.protectJob` agar berkas antrean tidak terhapus saat pembersihan ruang kerja.
- **Auto-Update In-App Resmi GitHub Releases (`GitHubAppUpdater` + `InstallStatusReceiver` + `AppUpdateModalSheet`):**
  - Memeriksa metadata `https://github.com/bimofakot/mass-print/releases/latest/download/version.json` di latar belakang saat aplikasi dibuka (jika diaktifkan di Pengaturan) maupun manual dari ikon pembaruan Top App Bar & menu Pengaturan, lengkap dengan titik indikator **Teal** saat pembaruan tersedia.
  - Mengunduh APK resmi via `HttpURLConnection` (HTTPS-only dengan penanganan redirect) langsung ke `cacheDir/updates/` memakai `LinearWavyProgressIndicator` tanpa terbentur batas kuota `DownloadManager` Android 16, disertai verifikasi integritas **SHA-256** otomatis sebelum instalasi.
  - Memeriksa `canRequestPackageInstalls()` (`REQUEST_INSTALL_PACKAGES` API 26+) dengan `LifecycleResumeEffect` saat kembali dari Pengaturan, memasang APK melalui `PackageInstaller.Session` + explicit `PendingIntent` (`FLAG_MUTABLE`) + `InstallStatusReceiver` (`exported = false`), fallback `FileProvider` (`ACTION_VIEW`), serta pembersihan otomatis direktori `cacheDir/updates/`.
- **Pengujian Unit & Robolectric (`BatchAndUpdaterTest`):** Verifikasi pencetakan berurutan campuran PDF/Foto/Resi ke `HistoryRepository`, pembatalan item aktif maupun seluruh antrean, proteksi `DocumentWorkspace.protectJob`, parser `version.json`, unduhan ke `cacheDir/updates/`, penolakan APK apabila `SHA-256` tidak cocok, pemeriksaan `canRequestPackageInstalls()`, `PackageInstaller.Session` + `InstallStatusReceiver`, dan URI `FileProvider`.

### Diperbarui
- Pembaruan versi aplikasi ke `0.7.0` (`versionCode = 700`) di `app/build.gradle.kts`, `AppVersionInfo`, `ChangelogCatalog`, `version.json`, `ROADMAP.md`, dan `README.md`.

---

## [0.6.1] - 2026-12-17

Pembaruan pemeliharaan yang menstandarkan paket aplikasi ke `com.massbim.massprint`, mengintegrasikan *library* bersama `android-core:v0.1.0` via JitPack, dan menyelaraskan toolchain serta CI/CD.

### Diubah
- **Standarisasi Package & Application ID (`com.massbim.massprint`):** Rename menyeluruh *namespace*, `applicationId`, struktur direktori *source* & *test*, seluruh deklarasi `package`/`import`/FQN, `res/xml/printservice.xml`, string `ACTION_*` internal di `JustInTimePermissionHelper` dan `MassPrintForegroundService`, serta referensi rilis di `release.yml` dan dokumentasi.
- **Integrasi Library Bersama (`com.github.bimofakot:android-core:v0.1.0`):** Memakai `CrashRecoveryManager` terpusat dari paket `com.massbim.core.common.crash` via JitPack dan menghapus folder lokal `core/crash/`.
- **Penyelarasan Toolchain & CI/CD:** Pembaruan ke Gradle `9.9.4`, AGP `9.5.3`, Kotlin `2.5.0`, Compose BOM `2026.12.00`, Coroutines `1.11.0`, `minSdk 26`, `targetSdk/compileSdk 37`, JDK `17`, serta pemisahan workflow `.github/workflows/ci.yml` dan `release.yml`.
- **Konsistensi Versi:** Pembaruan `versionCode = 601` dan `versionName = "0.6.1"` di `app/build.gradle.kts`, `AppVersionInfo`, `ChangelogCatalog`, `version.json`, `ROADMAP.md`, dan `README.md`.

---

## [0.6.0] - 2026-12-16

Rilis **Tahap 6** yang menghadirkan **Pengaturan 5 Kelompok Persisten**, **OemQuirkManager** beserta Bantuan 3 Langkah berilustrasi Canvas, **In-App Changelog ("Apa yang Baru")**, serta **Layar Laporkan Masalah** ke `https://report.massbim.my.id` lengkap dengan *Crash Recovery*.

### Ditambahkan
- **Repositori & Menu Pengaturan 5 Kelompok (`SettingsRepository` + `filesDir/settings.json`):**
  - Penyimpanan atomik (`.tmp` + `fd.sync()` + pemindahan atomik) dengan reaktivitas `StateFlow` dan migrasi mulus dari pengaturan versi sebelumnya.
  - Lima kelompok terstruktur: **1. Cetak Bawaan** (kertas, warna, kualitas, Smart Guard F4, jaga layar tetap menyala), **2. Printer & Driver Offline** (otomatis unduh CDN, pemilih Wi-Fi sistem, bersihkan cache `active_job`), **3. Tampilan & Aksesibilitas** (Tema, Dynamic Color, Mode Lansia `1,22×` / `64 dp`), **4. Pembaruan & Catatan Versi**, serta **5. Bantuan, Diagnostik & Laporan**.
- **`OemQuirkManager` & Bantuan 3 Langkah Canvas (`HelpAndDiagnosticsScreen`):**
  - Deteksi otomatis perangkat **OPPO / Vivo / Realme / OnePlus / iQOO** dengan pintasan pengaturan OTG 10 menit, **Xiaomi / Redmi / POCO (HyperOS / MIUI)** untuk panduan penghemat baterai & izin pemasangan, serta **Samsung One UI** dengan informasi jeda stabilisasi USB **150 ms**.
  - Layar panduan 3 langkah berilustrasi vektor Canvas serta panel diagnostik teknis satu-ketuk salin.
- **In-App Changelog ("Apa yang Baru") (`ChangelogScreen` + `ChangelogCatalog`):**
  - Tampilan dekoratif gradien **Cobalt → Teal**, kartu timeline versi, lencana kategori berwarna (*Fitur Baru*, *Peningkatan*, *Perbaikan*), sapaan otomatis 1× saat versi aplikasi meningkat, dan isi yang sinkron dengan `CHANGELOG.md`.
- **Lapor Masalah & Pemulihan Crash (`BugReportRepository` + `BugReportScreen` + `CrashRecoveryManager`):**
  - Chip template cepat, validasi anti-spam minimal **10 kata** dan jeda **60 detik**, lampiran hingga **3 gambar** via Android Photo Picker (`PickVisualMedia`, tanpa izin galeri luas) yang dikompresi ke JPEG (`<= 500 KB`, maks `1080 px`), opsional email balasan & info perangkat/printer, header `X-MassPrint-Client: massprint-android-v1` + `X-MassPrint-App-Version` + `versionCode` ke `https://report.massbim.my.id`, fallback `ACTION_SEND`/`ACTION_SEND_MULTIPLE` ke `bimo@massbim.my.id`, serta penangkapan error ke `cacheDir/last_crash.txt`.
- **Pengujian Unit (`SettingsOemReportTest`):** Verifikasi atomik `settings.json`, migrasi preferensi lama, deteksi OEM quirk, validasi anti-spam 10 kata & cooldown 60 detik, kompresi foto `<= 500 KB`, header upload HTTPS, serta pemulihan `last_crash.txt`.

### Diperbarui
- Pembaruan versi aplikasi ke `0.6.0` (`versionCode = 600`) di `app/build.gradle.kts`, `AppVersionInfo`, `version.json`, Pengaturan, `ROADMAP.md`, dan `README.md`.

---

## [0.5.0] - 2026-12-16

Rilis **Tahap 5** yang menghadirkan **Driver On-Demand GitHub CDN** dengan verifikasi **SHA-256** serta integrasi penuh ke menu **Cetak Sistem Android (`MassPrintSystemService`)** agar pengguna bisa mencetak langsung dari WhatsApp, Chrome, dan Galeri.

### Ditambahkan
- **Repositori Driver On-Demand (`DriverProfileRepository`):**
  - Memeriksa cache offline `filesDir/drivers/` terlebih dahulu sebelum mengakses jaringan.
  - Mengunduh katalog `drivers/drivers-index.json` via CDN `raw.githubusercontent.com`, mencocokkan berurutan `VID:PID` → `MFG+MDL` → `CMD`, mengunduh profil JSON (`< 200 KB`), memverifikasi checksum **SHA-256**, dan menyimpannya secara atomik (`.tmp` + `fd.sync()` + pemindahan atomik).
  - Menyediakan fallback profil generik bawaan per protokol ketika perangkat sedang offline atau model belum terdaftar, serta melengkapi `drivers/drivers-index.json` dan `drivers/profiles/*.json` dengan checksum SHA-256 terverifikasi.
- **UX Progres Ramah & Pelaporan Printer (`HardwarePrinterPickerSheet`):**
  - Kartu status driver dengan `LoadingIndicator` Material 3 saat memeriksa cache/mengunduh profil serta lencana jumlah profil offline di Pengaturan.
  - Tombol **"Laporkan Printer Belum Terbaca"** beserta dialog diagnostik otomatis untuk menyalin info VID/PID/CMD ke papan klip atau membuka formulir `printer-report.yml` di GitHub.
- **Layanan Cetak Sistem Android (`MassPrintSystemService` + `res/xml/printservice.xml`):**
  - Terdaftar dengan izin `BIND_PRINT_SERVICE` untuk mempublikasikan printer aktif (USB, Bluetooth, Wi-Fi, maupun profil Simulasi) beserta dukungan ukuran kertas **F4 (215 × 330 mm)** dan **Thermal 58/80 mm** ke dialog Cetak sistem Android.
  - Seluruh eksekusi pekerjaan cetak berjalan di *coroutine scope* milik `MassPrintSystemService` sendiri tanpa memanggil *Foreground Service* eksternal sehingga bebas `ForegroundServiceStartNotAllowedException` di Android 14–17.
- **Pengujian Unit (`DriverAndSystemServiceTest`):** Verifikasi cache offline, unduhan CDN + prioritas `VID:PID → MFG+MDL → CMD`, penolakan checksum SHA-256 palsu, pemetaan atribut `PrintService`, serta validitas checksum seluruh berkas `drivers/profiles/*.json`.

### Diperbarui
- Pembaruan versi aplikasi ke `0.5.0` (`versionCode = 500`) di `app/build.gradle.kts`, `version.json`, Pengaturan, dialog Pembaruan, `ROADMAP.md`, dan `README.md`.

---

## [0.4.0] - 2026-12-16

Rilis **Tahap 4** yang mengaktifkan **Mesin Cetak Hardware Universal** 100% Pure Kotlin untuk printer fisik **USB OTG Class 7**, **Bluetooth Dual Stack (Classic SPP & BLE GATT)**, dan **Wi-Fi IPP (`NsdManager`)** tanpa pop-up izin saat startup.

### Ditambahkan
- **Izin Just-in-Time (API 24–37, nol pop-up startup):**
  - Explicit `PendingIntent` (`FLAG_MUTABLE` API 31+) untuk permintaan izin USB.
  - Bluetooth adaptif: `ACCESS_FINE_LOCATION` (API 24–30) vs `BLUETOOTH_SCAN` (`neverForLocation`) + `BLUETOOTH_CONNECT` (API 31+).
  - Wi-Fi lokal adaptif: memprioritaskan `NsdManager` System Picker (`DiscoveryRequest.FLAG_SHOW_PICKER`) dengan fallback `NEARBY_WIFI_DEVICES` (`neverForLocation`) / `ACCESS_LOCAL_NETWORK` (API 37+) serta input IP manual.
  - Izin `POST_NOTIFICATIONS` (API 33+) diminta tepat saat pengguna mengetuk **Cetak**, serta registrasi `BroadcastReceiver` memakai `ContextCompat.RECEIVER_EXPORTED` / `RECEIVER_NOT_EXPORTED` sesuai jenis broadcast.
- **USB Multi-Interface & IEEE-1284 (`UsbPrinterTransport`):** Pemeriksaan `FEATURE_USB_HOST`, `res/xml/usb_device_filter.xml` (Class 7), klaim eksklusif hanya antarmuka `USB_CLASS_PRINTER` (`7`) agar antarmuka Scanner `0xFF` pada printer multifungsi (mis. Epson L350) tidak terganggu, pembacaan `IEEE-1284` (`MFG`, `MDL`, `CMD`, `VID`, `PID`), serta jeda stabilisasi **150 ms** khusus perangkat Samsung.
- **5 Jalur Protokol Pure Kotlin (streaming strip 256 px dari `BandedStripRenderer`):**
  1. **IPP-over-USB (`interfaceProtocol == 0x04`) & Wi-Fi IPP (`NsdManager`):** HTTP/1.1 + IPP `Print-Job (0x0002)` PWG Raster (`RaS2`) / PDF Direct.
  2. **Epson ESC/P2 & ESC/P-R:** ESC/P2 (`0x00*3` + `ESC 0x01 @EJL 1284.4`, `ESC @`, `ESC ( R "REMOTE1"`, `ESC ( G`, 5-byte presisi `ESC ( U`, `ESC i` PackBits RLE, `0x0C`) untuk L350/L120/L310; ESC/P-R (`stjb`/`stpg`/`dsnd` 24-bit RGB) untuk EcoTank baru.
  3. **Canon IVEC / BJL-USB:** `BJLSTART`–`BJLEND` + XML IVEC + raster terkompresi Deflate (`PIXMA iP2770/MP287/G2010`).
  4. **HP PCL 3 GUI / PCL 5-6, Brother Raster, dan Samsung/Xerox SPL (QPDL).**
  5. **Bluetooth Dual Stack (ESC/POS & TSPL):** Classic SPP (`withTimeoutOrNull(8000)`, fallback kanal 1) & BLE GATT (`CompletableDeferred` pada `onMtuChanged`/`onCharacteristicWrite`, fallback `WRITE_TYPE_NO_RESPONSE`/`DEFAULT`) lengkap dengan **Floyd-Steinberg 1-bit Dithering** (58mm 384 dot / 80mm 576 dot) dan *buffer pacing* (18 ms per 768 byte).
- **Keandalan Transfer & Foreground Service (`MassPrintForegroundService`):** Deteksi ramah printer GDI tertutup (seperti Canon CAPT `LBP2900`), `bulkTransfer` maks **16 KB/chunk** + `ensureActive()`, polling status Bulk-IN / `GET_PORT_STATUS` jujur 3 tahap (*Menyiapkan Halaman → Mengirim ke Printer → Selesai Tercetak*) beserta deteksi kertas habis / penutup terbuka, tombol **"Batalkan Cetak"**, layanan latar depan `connectedDevice`, serta `PARTIAL_WAKE_LOCK` yang selalu dilepas di blok `finally`.
- **Pemilih Printer Fisik (`HardwarePrinterPickerSheet`) & Uji Unit (`HardwareProtocolTest`):** Lembar pemilih USB/Bluetooth/Wi-Fi langsung dari kartu status Beranda serta rangkaian unit test JUnit/Robolectric untuk seluruh parser, detektor protokol, dan 5 jalur encoder.

### Diperbarui
- Pembaruan versi aplikasi ke `0.4.0` (`versionCode = 400`) di `app/build.gradle.kts`, `version.json`, Pengaturan, dan dialog Pembaruan.

---

## [0.3.0] - 2026-12-16

Rilis **Tahap 3** yang menghadirkan **Studio Alat Cetak Praktis** (100% Pure Kotlin + `PdfDocument`), ketahanan state layar Pratinjau saat rotasi atau lipat layar, serta riwayat cetak persisten dengan tombol **Cetak Ulang**.

### Ditambahkan
- **Studio Alat Cetak (Grid 2 Kolom → PDF `active_job/` → Pratinjau):**
  - **Cetak KTP / Kartu Bolak-Balik (`KtpStudioScreen`):** Bingkai interaktif geser, perbesaran (zoom), dan putar 90° untuk sisi depan dan belakang, ditata presisi **85,6 × 53,98 mm** di 1 lembar A4 (atas-bawah atau berdampingan) lengkap dengan tanda siku garis potong.
  - **Pas Foto Otomatis (`PasFotoStudioScreen`):** Bingkai penyesuai rasio foto dengan `ButtonGroup` ukuran standar Indonesia (**2×3 cm**, **3×4 cm**, **4×6 cm**) dan `SliderState` jumlah **1–12 lembar** menjadi kisi A4 otomatis.
  - **Potong & Cetak Label Resi Marketplace (`ResiStudioScreen`):** Impor resi PDF atau gambar, pemangkasan tepi putih otomatis (*auto-trim*) berbasis algoritma pemindaian piksel murni Kotlin, serta penyusunan ke format **A6 (105 × 148 mm)** atau **4-in-1 A4** lengkap dengan garis pandu potong.
  - **Cek Nozzle & Tes Cetak (`NozzleStudioScreen`):** Generator pola tangga garis presisi kanal **CMYK** (*Cyan, Magenta, Yellow, Black*) maupun mode **Hitam Saja**, kotak keselarasan kepala cetak, serta teks uji ukuran bertingkat untuk perawatan printer.
- **Ketahanan State Pratinjau (`PreviewViewModel` + `SavedStateHandle`):** Penyimpanan otomatis dokumen aktif, konfigurasi kertas/filter/salinan, halaman aktif, level zoom, dan dialog pratinjau agar aman saat layar diputar atau perangkat lipat dibuka-tutup, disertai proteksi pembersihan cache *cold-start* agar berkas `active_job/` tidak terhapus ketika rotasi.
- **Riwayat Persisten Atomik (`HistoryRepository` + `filesDir/history.json`):** Penulisan atomik berkas JSON menggunakan `.tmp` + `fd.sync()` + pemindahan atomik, migrasi otomatis dari penyimpanan lama, pengarsipan aman berkas cetak ulang di `filesDir/history_docs/`, tombol **Cetak Ulang**, hapus per entri, serta **Monitor Antrean Aktif** pada layar Riwayat.
- **Pengujian Unit JUnit & Robolectric (`StudioLayoutTest`, `HistoryRepositoryTest`, `MassPrintRobolectricTest`):** Verifikasi tata letak presisi KTP, kisi pas foto 1–12 lembar, algoritma *auto-trim* & pagination resi A6/4-in-1 A4, tata letak cek nozzle CMYK, ketahanan penulisan atomik `history.json`, serta pemulihan `PreviewViewModel`.

### Diperbarui
- Pembaruan versi aplikasi ke `0.3.0` (`versionCode = 300`) di `app/build.gradle.kts`, `version.json`, menu Pengaturan, dan dialog Pembaruan.
- Peningkatan layar Pratinjau dengan opsi **"Coba Halaman 1 Dulu"** pada `SplitButton` serta pengaktifan `keepScreenOn` otomatis saat mencetak dan jeda pembalikan kertas *Manual Duplex*.

---

## [0.2.0] - 2026-12-13

Rilis **Tahap 2** yang menghadirkan mesin render hemat memori (< 15 MB RAM), ruang kerja berkas sementara otomatis, penerimaan berkas dari aplikasi lain, dan konverter nyata multi-format (PDF, Gambar, Web, `.docx`, dan `.xlsx`).

### Ditambahkan
- **Ruang Kerja Dokumen & Pembersihan Otomatis (`DocumentWorkspace`):** Pengelolaan berkas aktif terisolasi di `cacheDir/active_job/` dengan *auto-cleanup* saat aplikasi dimulai, pekerjaan cetak selesai/dibatalkan, serta tombol **Bersihkan Cache** manual dan indikator ukuran cache di menu Pengaturan.
- **Penerimaan Berkas Masuk (`ACTION_SEND`, `ACTION_SEND_MULTIPLE`, `ACTION_VIEW`):** Mendukung kiriman langsung PDF, gambar, `.docx`, dan `.xlsx` dari WhatsApp, Galeri, atau File Manager. Salinan stream `ContentResolver` dilakukan segera di *background coroutine* sebelum izin URI sementara kedaluwarsa, dan banyak berkas digabung otomatis menjadi satu dokumen multi-halaman di Layar Pratinjau.
- **Mesin Banded / Strip Rendering (< 15 MB RAM):** Rendering pita horizontal setinggi 256 px (`ARGB_8888`) menggunakan translasi vertikal `Matrix`, penerapan filter langsung, dan pelepasan memori `bitmap.recycle()` di akhir setiap siklus pita.
- **Pembaca PDF & Dukungan PDF Terkunci (`PdfStripSource`):** Integrasi `PdfRenderer` dengan deteksi otomatis ukuran kertas F4 vs A4 dari dimensi halaman. PDF terkunci kata sandi ditangani ramah melalui dialog sandi `OutlinedSecureTextField` pada Android 15+ (serta Android 12–14 dengan SDK Extension >= 13 via `PdfRendererPreV`), dan dialog panduan buka kunci pada Android 7–10.
- **Pemroses Foto Cerdas (`ImageProcessor`):** Dekode bertahap aman (`inJustDecodeBounds` + `inSampleSize`), koreksi rotasi otomatis via `ExifInterface`, kalkulasi estimasi DPI terhadap kertas target dengan lencana peringatan `< 120 DPI` untuk foto terkompresi WhatsApp, serta algoritma Pure Kotlin **Putihkan Latar Dokumen** (luminansi + kontras lokal) yang terhubung ke sakelar Pratinjau dan tombol **Tahan untuk lihat asli**.
- **Konverter Halaman Web (`WebPageConverter`):** Pemeriksaan paket WebView sistem via `WebViewCompat`, dukungan **Mode Baca Bersih** dan **Halaman Penuh**, rendering langsung ke `PdfDocument` menggunakan `enableSlowWholeDocumentDraw()` dan `postVisualStateCallback`, serta *fallback* pengurai teks HTML ke `StaticLayout` bila WebView tidak tersedia.
- **Pengurai Office Murni Kotlin (`OfficePureParser`):** Pembacaan `.docx` (termasuk gambar `word/media/*` sebagai *inline base64*) dan `.xlsx` (semua *sheet* berurutan dengan tata letak *Fit All Columns to 1 Page Width*) memakai `ZipInputStream` dan `XmlPullParser` tanpa Apache POI, lengkap dengan validasi *magic bytes* ZIP (`50 4B 03 04`), pesan ramah untuk berkas `.doc`/`.xls` lama, serta batas pengaman anti-ZIP-bomb.

### Diperbarui
- Pembaruan label versi aplikasi ke `0.2.0` (`versionCode = 2`) di Gradle, `version.json`, Pengaturan, dan dialog Info Pembaruan.
- Integrasi kartu Beranda (**Cetak Dokumen**, **Cetak Foto**, **Cetak Halaman Web**) langsung ke konverter nyata tanpa meminta izin penyimpanan luas.

---

## [0.1.0] - 2026-12-13

Rilis perdana **Tahap 1** sebagai fondasi antarmuka, pratinjau tata letak cerdas, dan simulasi alur cetak di perangkat Android.

### Ditambahkan
- **Antarmuka Material 3 Adaptif:** Dukungan penuh tata letak responsif untuk ponsel, tablet, dan perangkat lipat dengan navigasi bawah/samping otomatis serta dukungan mode Terang, Gelap, Sistem, dan Dynamic Color.
- **Beranda & Pemilih Berkas Aman:** Akses cepat dokumen terbaru, empat dokumen demo siap uji (Surat Dinas F4, Invoice A4, Foto A6, dan Struk Thermal 58 mm), serta pemilih berkas dan foto bawaan Android tanpa izin penyimpanan berlebih.
- **Alat Cetak (Studio Foto & Halaman Web):** Pembukaan berkas foto dari galeri dengan deteksi resolusi otomatis serta penangkapan alamat halaman web ke pratinjau mode baca bersih.
- **Pratinjau Dokumen Interaktif & Smart Guard F4:** Tampilan kertas proporsional untuk **A4**, **F4 (215 × 330 mm)**, **A6**, **Thermal 58 mm**, dan **Thermal 80 mm**, dilengkapi peringatan otomatis ketika dokumen F4 dibuka pada pengaturan kertas A4.
- **Kontrol Pengaturan Cetak Lengkap:** Pilihan mode **Berwarna / Hitam-Putih**, tiga tingkat kualitas (**Hemat Tinta**, **Standar Rapi**, **Foto Tajam**), penggabungan halaman (**Normal**, **2-in-1**, **4-in-1**), orientasi Potret/Lanskap, rentang halaman khusus, urutan terbalik, dan jumlah salinan.
- **Panduan Bolak-Balik Manual & Uji Halaman 1:** Alur cetak dua tahap (halaman ganjil lalu jeda pembalikan tumpukan kertas untuk halaman genap) serta tombol uji cetak halaman pertama saja.
- **Filter Visual Pra-Cetak:** Pratinjau langsung filter **Hitam-Putih**, **Putihkan Latar**, dan pengaturan **Kontras**.
- **Mode Ramah Lansia & Riwayat Cetak Lokal:** Peningkatan ukuran teks serta area sentuh yang lebih lega di menu Pengaturan, disertai pencatatan riwayat cetak lokal di perangkat.
- **Mode Simulasi Printer:** Profil simulasi **Epson L350 (Inkjet Warna)** dan **Thermal 58mm (Struk Bluetooth)** untuk menguji seluruh tahapan antrean cetak secara aman sebelum driver perangkat keras fisik diaktifkan pada rilis berikutnya.
- **Standar Repositori & CI/CD Awal:** Dokumentasi lengkap, registri indeks driver awal (`epson_l350`), lisensi Apache-2.0, serta konfigurasi rilis APK otomatis GitHub.

[Belum Dirilis]: https://github.com/bimofakot/mass-print/compare/v1.0.0...HEAD
[1.0.0]: https://github.com/bimofakot/mass-print/compare/v0.10.0...v1.0.0
[0.10.0]: https://github.com/bimofakot/mass-print/compare/v0.9.0...v0.10.0
[0.9.0]: https://github.com/bimofakot/mass-print/compare/v0.8.0...v0.9.0
[0.8.0]: https://github.com/bimofakot/mass-print/compare/v0.7.0...v0.8.0
[0.7.0]: https://github.com/bimofakot/mass-print/compare/v0.6.1...v0.7.0
[0.6.1]: https://github.com/bimofakot/mass-print/compare/v0.6.0...v0.6.1
[0.6.0]: https://github.com/bimofakot/mass-print/compare/v0.5.0...v0.6.0
[0.5.0]: https://github.com/bimofakot/mass-print/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/bimofakot/mass-print/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/bimofakot/mass-print/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/bimofakot/mass-print/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/bimofakot/mass-print/releases/tag/v0.1.0
