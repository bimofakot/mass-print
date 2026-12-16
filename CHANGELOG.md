# Catatan Perubahan (Changelog)

Seluruh perubahan penting pada proyek **Mass Print** (`com.massprint.massbim`) didokumentasikan di berkas ini.

Format penulisan mengikuti standar [Keep a Changelog](https://keepachangelog.com/id-ID/1.1.0/) dan penomoran versi mengacu pada [Semantic Versioning](https://semver.org/lang/id/).

## [Belum Dirilis]

### Direncanakan
- Integrasi driver USB OTG Class 7, Bluetooth Dual Stack (SPP/BLE GATT), dan Wi-Fi IPP (`NsdManager`) dengan izin *just-in-time*.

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

[Belum Dirilis]: https://github.com/bimofakot/mass-print/compare/v0.3.0...HEAD
[0.3.0]: https://github.com/bimofakot/mass-print/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/bimofakot/mass-print/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/bimofakot/mass-print/releases/tag/v0.1.0
