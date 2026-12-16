# Peta Jalan Pengembangan Mass Print

Dokumen ini merangkum arah pengembangan **Mass Print** (`com.massprint.massbim`) dari fondasi antarmuka awal hingga dukungan cetak multi-protokol penuh dan pemindaian dokumen cerdas. Prioritas dapat menyesuaikan masukan komunitas serta laporan perangkat printer dari pengguna.

---

## Fase 1: Fondasi Aplikasi & Mesin Cetak Inti (`v0.1.0` s/d `v1.0.0`)

- [x] **v0.1.0 — Fondasi Antarmuka, Pratinjau Cerdas & Mode Simulasi**
  - Arsitektur Jetpack Compose + Material 3 adaptif (ponsel, tablet, dan layar lipat) berbahasa Indonesia penuh.
  - Dukungan ukuran kertas **A4**, **F4 (215 × 330 mm)**, **A6**, **Thermal 58 mm**, dan **Thermal 80 mm**.
  - Fitur **Smart Guard F4** untuk mencegah terpotongnya tanda tangan pada dokumen Folio/F4.
  - Pengaturan cetak lengkap: Hitam-Putih/Berwarna, kualitas (Hemat Tinta, Standar Rapi, Foto Tajam), gabung halaman `2-in-1` / `4-in-1`, rentang halaman, urutan terbalik, Uji Halaman 1, dan Panduan Bolak-Balik Manual.
  - Filter visual pra-cetak (Hitam-Putih, Putihkan Latar, Kontras), Studio Foto & Halaman Web, Mode Ramah Lansia, Riwayat Cetak Lokal, dan Mode Simulasi (Epson L350 & Thermal 58 mm).
- [x] **v0.2.0 — Ruang Kerja Dokumen, Render Strip (< 15 MB RAM) & Konverter Multi-Format**
  - Ruang kerja `DocumentWorkspace` (`cacheDir/active_job/`) dengan pembersihan otomatis berkas sementara serta dukungan *intent* masuk (`ACTION_SEND`, `ACTION_SEND_MULTIPLE`, `ACTION_VIEW`) dari WhatsApp, Galeri, dan File Manager.
  - Mesin **Banded / Strip Rendering** per pita horizontal 256 px dengan siklus `bitmap.recycle()` langsung agar konsumsi RAM tetap `< 15 MB` untuk dokumen puluhan halaman.
  - Konverter multi-format nyata: `PdfStripSource` (termasuk PDF terkunci sandi API 31+/35+ & panduan ramah API 24–30), `ImageProcessor` (rotasi Exif, peringatan `< 120 DPI`, filter Pure Kotlin *Putihkan Latar Dokumen*), `WebPageConverter` (`WebViewCompat` + Mode Baca Bersih + fallback `StaticLayout`), serta `OfficePureParser` (`.docx` & `.xlsx` multi-sheet murni Kotlin anti-ZIP-bomb).
  - Deteksi otomatis rasio F4 vs A4 pada *Smart Guard Banner*, lencana peringatan DPI rendah, dan integrasi penuh ke Beranda, Layar Pratinjau, serta info pembersihan cache di Pengaturan.
- [ ] **v0.3.0 — Cetak Thermal Bluetooth Classic & BLE**
  - Pemindaian dan koneksi printer struk Bluetooth Classic (SPP) serta Bluetooth Low Energy (GATT).
  - Konversi gambar, logo toko, QR Code, dan resi ke bitmap 1-bit tajam memakai algoritma **Floyd-Steinberg Dithering**.
  - Perintah ESC/POS lengkap (potong kertas otomatis, laci kasir, densitas pemanas).
- [ ] **v0.4.0 — Penemuan Wi-Fi Lokal (`NsdManager`) & IPP / IPP-over-USB**
  - Penemuan printer nirkabel otomatis di jaringan Wi-Fi lokal menggunakan Android `NsdManager` (mDNS/Bonjour).
  - Implementasi klien **IPP (Internet Printing Protocol)** dan **IPP-over-USB** untuk printer modern lintas merek tanpa driver khusus.
- [ ] **v0.5.0 — Ekspansi Protokol Canon, HP, Brother & Pembaruan Profil Driver**
  - Dukungan awal **Canon IVEC / BJNP**, **HP PCL**, **Brother**, dan **SPL (Samsung Printer Language)**.
  - Sinkronisasi indeks profil driver ringan (`drivers-index.json`) secara opsional agar dukungan model baru bisa bertambah tanpa menunggu rilis APK penuh.
- [ ] **v0.8.0 — Cetak Massal (Batch), Pemotong Resi & Pemeriksa Pembaruan APK**
  - Antrean cetak banyak berkas sekaligus (PDF, gambar, dan paket resi marketplace/KTP siap tata letak).
  - Pemeriksa pembaruan rilis mandiri berbasis `version.json` lengkap dengan verifikasi checksum SHA-256.
- [ ] **v1.0.0 — Rilis Stabil Publik**
  - Pengujian lintas seri printer populer di Indonesia bersama komunitas.
  - Optimasi performa akhir, aksesibilitas lengkap, dan stabilitas antrean cetak jangka panjang.

---

## Fase 2: Ekspansi Pemindaian Dokumen (`v1.1.0+ Scan`)

- [ ] **v1.1.0 — Pemindai Kamera Cerdas (Dokumen A4 & F4)**
  - Pengambilan gambar kamera dengan deteksi tepi kertas otomatis dan koreksi perspektif agar hasil lurus seperti mesin scanner datar.
  - Peningkatan keterbacaan otomatis (pembersihan bayangan, penajaman teks, dan pemutihan latar).
- [ ] **v1.2.0 — Mode Scan KTP, Kartu Identitas & Resi Praktis**
  - Tata letak khusus cetak dua sisi kartu KTP/SIM dalam satu lembar A4 atau F4 secara presisi tanpa salah balik.
  - Pemangkasan cepat resi dan dokumen lipat agar siap langsung dicetak ke printer inkjet maupun thermal.
- [ ] **v1.3.0+ — Scan Multi-Halaman ke PDF & Alur Scan-lalu-Cetak**
  - Gabungkan beberapa hasil pindaian ke satu berkas PDF lokal atau kirim langsung ke antrean **Mass Print** dalam sekali ketuk.

---

Punya usulan fitur atau perangkat printer yang ingin segera didukung? Kunjungi [repositori Mass Print](https://github.com/bimofakot/mass-print/issues) atau hubungi **Massbim Dev** melalui [massbim.my.id](https://massbim.my.id).
