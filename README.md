<div align="center">
  <img src=".github/assets/banner.svg" alt="Mass Print — Cetak Banyak Dokumen dari HP, Tanpa Ribet dan Tanpa Kabel Khusus" width="100%" />

  <br />
  <br />

  <a href="https://github.com/bimofakot/mass-print/releases/latest">
    <img src="https://img.shields.io/github/v/release/bimofakot/mass-print?include_prereleases&label=Rilis%20Terbaru&color=2563EB&style=for-the-badge" alt="Rilis Terbaru" />
  </a>
  <a href="https://github.com/bimofakot/mass-print/releases">
    <img src="https://img.shields.io/github/downloads/bimofakot/mass-print/total?label=Total%20Unduhan&color=0D9488&style=for-the-badge" alt="Total Unduhan" />
  </a>
  <a href="https://github.com/bimofakot/mass-print/actions/workflows/ci.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/bimofakot/mass-print/ci.yml?branch=main&label=CI%20Build&color=2563EB&style=for-the-badge" alt="Status CI Build" />
  </a>
  <a href="https://github.com/bimofakot/mass-print/actions/workflows/release.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/bimofakot/mass-print/release.yml?branch=main&label=Rilis%20APK&color=F59E0B&style=for-the-badge" alt="Status Rilis APK" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/github/license/bimofakot/mass-print?label=Lisensi&color=0F172A&style=for-the-badge" alt="Lisensi Apache-2.0" />
  </a>

  <br />
  <br />

  **[Unduh APK Terbaru](https://github.com/bimofakot/mass-print/releases/latest)** •
  **[Peta Jalan (`ROADMAP.md`)](ROADMAP.md)** •
  **[Catatan Perubahan (`CHANGELOG.md`)](CHANGELOG.md)** •
  **[Laporkan Printer Baru](https://github.com/bimofakot/mass-print/issues/new?template=printer-report.yml)** ([berkas template](.github/ISSUE_TEMPLATE/printer-report.yml))
</div>

---

## Mengapa Mass Print?

**Mass Print** (`com.massbim.massprint`) adalah aplikasi cetak seluler Android yang ringan, berbahasa Indonesia penuh, dan dirancang khusus untuk kebutuhan cetak nyata masyarakat Indonesia—mulai dari surat dinas **F4 (Folio 215 × 330 mm)**, tugas **A4**, foto **A6 (4×6)**, kartu **KTP**, hingga struk **Thermal 58 mm / 80 mm**.

Tanpa bergantung pada layanan cloud atau akun login, Mass Print memproses dokumen langsung di perangkat Android Anda dengan jejak memori yang sangat hemat.

> **Status Rilis (`v0.10.0`):** Versi `0.10.0` menghadirkan **Scanner Hardware Standar Universal (`eSCL / AirScan`)** melalui Wi-Fi (`_uscan._tcp`) dan kabel USB OTG (**IPP-over-USB** `Class 7 / Protocol 4`) lengkap dengan dukungan Kaca Datar, **ADF 1 Sisi / Bolak-Balik**, dan alur terpadu ***Scan-lalu-Cetak***—melengkapi **Kartu Koneksi Printer Universal**, **Tab Scan Kamera Pure Kotlin (Bebas GMS)**, **Cetak Massal (Batch Queue)**, **Auto-Update GitHub Releases (`SHA-256`)**, **Pengaturan 5 Kelompok**, **Driver On-Demand CDN**, **Menu Cetak Sistem (`PrintService`)**, dan **Mesin Cetak Hardware Universal**. Lihat rencana rilis `v1.0.0` di [Peta Jalan](ROADMAP.md).

---

## Fitur Utama

- **Dukungan Kertas Lengkap (Termasuk F4 / Folio):** Pilih ukuran **A4**, **F4 (215 × 330 mm)**, **A6**, **Thermal 58 mm**, dan **Thermal 80 mm** dengan rasio pratinjau akurat.
- **Smart Guard F4:** Mendeteksi otomatis dokumen berasio panjang F4 ketika profil kertas masih A4 dan memberi peringatan satu ketuk agar kolom tanda tangan bagian bawah tidak terpotong.
- **Pratinjau & Alat Cetak Lengkap:**
  - Mode warna **Berwarna** atau **Hitam-Putih**, serta kualitas **Hemat Tinta**, **Standar Rapi**, dan **Foto Tajam**.
  - Penggabungan halaman **Normal**, **2-in-1**, dan **4-in-1** untuk menghemat kertas.
  - Pemilihan rentang halaman fleksibel (contoh: `1, 3-5`) serta **Urutan Terbalik**.
  - **Panduan Bolak-Balik Manual (Manual Duplex):** Mencetak sisi ganjil terlebih dahulu, lalu memberi jeda pembalikan tumpukan kertas sebelum mencetak sisi genap.
  - **Uji Halaman 1:** Cek hasil cetak satu lembar terlebih dahulu sebelum mencetak banyak salinan.
- **Studio Alat Cetak Praktis:** Cetak **KTP / Kartu Bolak-Balik** (`85,6 × 53,98 mm`), **Pas Foto Otomatis** (`2×3`, `3×4`, `4×6 cm`), **Potong & Cetak Label Resi Marketplace** (*auto-trim* A6 / 4-in-1 A4), dan **Cek Nozzle CMYK**.
- **Filter Visual Pra-Cetak:** Opsi **Hitam-Putih**, **Putihkan Latar** (membersihkan bayangan kertas kusam/foto dokumen), dan pengaturan **Kontras**.
- **Konverter Multi-Format & Studio Foto / Web:** Muat berkas PDF (termasuk PDF terkunci), gambar, `.docx`/`.xlsx`, maupun halaman web secara aman lewat pemilih sistem Android tanpa izin penyimpanan berlebih.
- **Mode Ramah Lansia & Tema Adaptif:** Tersedia opsi tipografi lebih besar, tombol berjarak lega, tema Terang/Gelap/Sistem, dan dukungan Dynamic Color Android 12+.
- **Driver On-Demand & Menu Cetak Sistem (`PrintService`):** Otomatis memeriksa cache offline `filesDir/drivers/` dan mengunduh profil printer terverifikasi **SHA-256** (`< 200 KB`) dari GitHub CDN saat dibutuhkan, serta muncul langsung di dialog **Cetak** sistem Android (WhatsApp, Chrome, Galeri).
- **Pengaturan 5 Kelompok, Panduan OEM & Apa yang Baru:** Kendali cetak bawaan persisten (`filesDir/settings.json`), pintasan OTG/Baterai per merek HP (`OemQuirkManager`), bantuan 3 langkah berilustrasi Canvas, timeline *In-App Changelog*, serta pelaporan kendala aman ke `report.massbim.my.id` lengkap dengan pemulihan crash.
- **Pemindai Dokumen Dual-Mode (Kamera HP & Scanner Hardware `eSCL / AirScan`):**
  - **Kamera Pure Kotlin (Bebas GMS):** Pindai langsung lewat **CameraX** dengan deteksi tepi kertas Sobel, editor 4 titik sudut manual, perataan perspektif `Matrix.setPolyToPoly`, penjernihan *Bradley & Roth Integral Thresholding*, dan rotasi 90°.
  - **Scanner Hardware Universal (`eSCL / AirScan`):** Temukan scanner lintas merek lewat Wi-Fi (`_uscan._tcp` / Input IP) maupun kabel USB OTG (**IPP-over-USB Class 7 / Protocol 4**), pilih Kaca Datar / ADF 1 Sisi / ADF Bolak-Balik, mode warna, serta DPI, lalu gabungkan ke PDF untuk langsung masuk ke alur ***Scan-lalu-Cetak*** (Pratinjau, Simpan PDF, atau Antrean Massal).
- **Cetak Massal (Batch Queue):** Antrean cetak berurutan untuk banyak PDF, dokumen `.docx`/`.xlsx`, foto, dan label resi sekaligus (termasuk dari kiriman `ACTION_SEND_MULTIPLE`), lengkap dengan pengaturan kertas/warna/salinan per item, ubah urutan, progres langsung, dan pembatalan per antrean.
- **Auto-Update In-App Resmi (GitHub Releases):** Pemeriksaan rilis otomatis dengan titik indikator Teal, unduhan APK terukur ke `cacheDir/updates/`, verifikasi keamanan **SHA-256**, serta pemasangan mulus via `PackageInstaller.Session`.
- **Kartu Koneksi Universal & Riwayat Cetak Persisten:** Menyajikan status koneksi USB OTG, Bluetooth, dan Wi-Fi secara jujur lewat pemilih printer terpusat, mengizinkan pratinjau bebas semua ukuran kertas tanpa printer tersambung, serta mencatat riwayat pencetakan lokal lengkap dengan **Cetak Ulang**.

---

## Dukungan Protokol Cetak

Arsitektur mesin cetak Mass Print dirancang modular untuk menangani beragam jenis printer rumahan, kantor, percetakan, hingga kasir UMKM:

| Protokol / Transport | Jalur Koneksi | Target Perangkat | Keterangan Implementasi |
| :--- | :--- | :--- | :--- |
| **IPP-over-USB** | USB OTG (Class 7) | Printer modern bersertifikat IPP/Mopria via kabel USB | Komunikasi standar Internet Printing Protocol langsung lewat endpoint USB tanpa driver vendor tertutup |
| **Epson ESC/P2 & ESC/P-R** | USB OTG / Jaringan | Seri Epson L-Series (contoh: L350, L120, L310) & EcoTank | Pengiriman strip raster terkompresi PackBits (`ESC i`), kontrol margin, ejeksi `0C`, serta paket `stjb`/`stpg`/`dsnd` |
| **Canon IVEC / BJL-USB** | USB OTG | Seri Canon PIXMA (`iP2770`, `MP287`, `G2010`) | Enkapsulasi perintah cetak `BJLSTART`–`BJLEND` + XML IVEC + raster Deflate |
| **HP PCL / Brother / SPL** | USB OTG | Printer laser & inkjet HP (`PCL3`/`PCL5-6`), Brother, Samsung (`QPDL`) | Dukungan bahasa halaman PCL GUI/PCL 5-6 serta aliran raster khusus Brother dan SPL |
| **Bluetooth Classic & BLE + Floyd-Steinberg Dithering** | Bluetooth SPP / GATT | Printer struk Thermal 58 mm / 80 mm & Label TSPL | Konversi gambar/teks ke bitmap 1-bit tajam memakai algoritma *Floyd-Steinberg Dithering* + *buffer pacing* |
| **Wi-Fi Lokal (`NsdManager`)** | Wi-Fi / LAN Lokal | Printer jaringan mDNS / IPP (`_ipp._tcp`) | Penemuan printer via System Picker / mDNS `NsdManager` serta input IP manual |

> Ingin model printer Anda segera diprioritaskan? Kirim data VID/PID atau informasi seri printer melalui [Formulir Laporan Printer](https://github.com/bimofakot/mass-print/issues/new?template=printer-report.yml).

---

## Arsitektur Sistem

```mermaid
flowchart LR
    S["Scanner Hardware eSCL<br/>(Wi-Fi _uscan._tcp & IPP-over-USB)"] -->|"JPEG / PDF Multi-Halaman"| A
    A["Sumber Berkas, Tab Scan & Menu Sistem<br/>(CameraX, Scanner, WhatsApp, PDF, Studio)"] --> B["Pratinjau & Filter Visual<br/>(Smart Guard F4, Kontras, N-up)"]
    B --> C["Mesin Raster & Tata Letak<br/>(Margin, DPI, Strip 256px, Dithering)"]
    C --> D{"Router Protokol &<br/>Driver CDN (SHA-256)"}

    D -->|"USB OTG Class 7"| U["USB OTG Class 7<br/>(IPP-USB, ESC/P2, IVEC, PCL/SPL)"]
    D -->|"Bluetooth Dual Stack"| BT["Bluetooth Classic & BLE<br/>(ESC/POS & TSPL)"]
    D -->|"Wi-Fi Lokal mDNS"| WF["Wi-Fi Lokal NsdManager<br/>(IPP PWG Raster / PDF)"]
```

---

## Cara Pasang APK untuk Pengguna Awam

Anda tidak perlu mengerti pemrograman untuk mencoba **Mass Print** di ponsel Android:

1. **Unduh APK Resmi:** Buka halaman [Rilis Terbaru Mass Print](https://github.com/bimofakot/mass-print/releases/latest), lalu ketuk berkas bernama `MassPrint-vX.Y.Z.apk` untuk mengunduh.
2. **Verifikasi Keaslian (Opsional):** Jika ingin memastikan berkas tidak rusak atau diubah pihak ketiga, cocokkan nilai SHA-256 berkas unduhan dengan yang tercantum di halaman rilis atau `version.json`.
3. **Izinkan Pemasangan Aplikasi:** Ketuk berkas `.apk` yang selesai diunduh. Jika Android menampilkan pesan *"Demi keamanan, ponsel tidak diizinkan memasang aplikasi tak dikenal"*, ketuk **Pengaturan** → aktifkan **Izinkan dari sumber ini** untuk browser/pengelola berkas Anda, lalu tekan **Kembali**.
4. **Pasang & Jalankan:** Ketuk **Pasang (Install)**, tunggu beberapa detik, lalu buka **Mass Print** dari layar utama HP Anda.
5. **Hubungkan Printer & Cetak:** Hubungkan printer USB OTG (Class 7), Bluetooth Thermal/Label, atau Wi-Fi IPP lewat kartu **Koneksi Printer Universal** di Beranda—atau uji tata letak F4/A4/A6/Thermal terlebih dahulu secara bebas di layar **Pratinjau** dengan dokumen demo bawaan.

---

## Spesifikasi Teknis

| Komponen | Spesifikasi |
| :--- | :--- |
| **Package / Application ID** | `com.massbim.massprint` |
| **Toolchain Build** | Gradle `9.9.4` • AGP `9.5.3` • JDK `17` |
| **Bahasa Pemrograman** | Pure Kotlin `2.5.0` • Coroutines `1.11.0` |
| **Library Bersama** | `com.github.bimofakot:android-core:v0.1.0` (via JitPack) |
| **Antarmuka UI** | Jetpack Compose BOM `2026.12.00` / Material 3 `1.5.0` (Edge-to-Edge & Window Size Classes) |
| **Minimum Android** | `minSdk 26` (Android 8.0 Oreo) |
| **Target SDK** | `targetSdk 37` |
| **Compile SDK** | `compileSdk 37` (minor API 1) |
| **Target Jejak Memori** | Ringan (`RAM < 15 MB` untuk inti pengelola antrean & raster strip) |
| **Lisensi** | Apache License 2.0 |

---

## Pertanyaan yang Sering Diajukan (FAQ)

<details>
<summary><strong>Apakah Mass Print membutuhkan koneksi internet atau akun login?</strong></summary>
<br />
Tidak. Seluruh pratinjau, penyusunan tata letak, dan komunikasi printer lokal (USB OTG, Bluetooth, maupun Wi-Fi LAN) berlangsung langsung di perangkat Anda tanpa perlu login, langganan, atau mengunggah dokumen sensitif ke server luar.
</details>

<details>
<summary><strong>Apakah bisa mencoba tata letak kertas tanpa printer fisik terlebih dahulu?</strong></summary>
<br />
Bisa. Layar Pratinjau dan Antrean Cetak Massal tetap mengizinkan Anda menguji dokumen contoh dan seluruh ukuran kertas (<strong>A4</strong>, <strong>F4</strong>, <strong>A6</strong>, <strong>Thermal 58 mm</strong>, <strong>Thermal 80 mm</strong>), Smart Guard F4, dan filter visual secara bebas di perangkat; saat Anda mengetuk <strong>Cetak</strong>, aplikasi akan memandu Anda memilih printer USB OTG, Bluetooth, atau Wi-Fi IPP yang tersedia.
</details>

<details>
<summary><strong>Kabel apa yang dibutuhkan untuk mencetak lewat USB dari HP?</strong></summary>
<br />
Anda hanya memerlukan kabel printer USB Type-B bawaan printer ditambah adaptor <strong>USB OTG (On-The-Go)</strong> standar yang cocok dengan lubang pengisi daya HP Anda (USB-C atau Micro-USB)—tidak perlu kabel konverter khusus yang mahal.
</details>

<details>
<summary><strong>Bagaimana cara agar printer saya bisa didukung di Mass Print?</strong></summary>
<br />
Silakan buka halaman <a href="https://github.com/bimofakot/mass-print/issues/new?template=printer-report.yml">Laporan Printer Baru</a> dan tuliskan merek, seri printer, serta informasi koneksi (USB VID/PID, Bluetooth, atau Wi-Fi) agar tim dan komunitas dapat menambahkan profil drivernya ke folder <code>drivers/profiles/</code>.
</details>

<details>
<summary><strong>Apakah aplikasi ini gratis dan open-source?</strong></summary>
<br />
Ya, Mass Print dirilis terbuka di bawah lisensi <strong>Apache License 2.0</strong>. Siapa pun dapat menggunakannya secara gratis, memeriksa kode sumbernya, atau ikut berkontribusi.
</details>

---

<div align="center">
  Dikembangkan dengan sepenuh hati oleh <strong>Massbim Dev</strong> •
  <a href="https://massbim.my.id">massbim.my.id</a> •
  <a href="mailto:bimo@massbim.my.id">bimo@massbim.my.id</a>
  <br />
  <sub>Hak Cipta &copy; 2026 Massbim Dev. Dililis di bawah Lisensi Apache-2.0.</sub>
</div>
