<div align="center">
  <img src="assets/banner.svg" alt="Mass Print — Cetak Banyak Dokumen dari HP, Tanpa Ribet dan Tanpa Kabel Khusus" width="100%" />

  <br />
  <br />

  <a href="https://github.com/bimofakot/mass-print/releases/latest">
    <img src="https://img.shields.io/github/v/release/bimofakot/mass-print?include_prereleases&label=Rilis%20Terbaru&color=2563EB&style=for-the-badge" alt="Rilis Terbaru" />
  </a>
  <a href="https://github.com/bimofakot/mass-print/releases">
    <img src="https://img.shields.io/github/downloads/bimofakot/mass-print/total?label=Total%20Unduhan&color=0D9488&style=for-the-badge" alt="Total Unduhan" />
  </a>
  <a href="https://github.com/bimofakot/mass-print/actions/workflows/ci-release.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/bimofakot/mass-print/ci-release.yml?branch=main&label=CI%2FCD%20Rilis&color=F59E0B&style=for-the-badge" alt="Status CI/CD" />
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

**Mass Print** (`com.massprint.massbim`) adalah aplikasi cetak seluler Android yang ringan, berbahasa Indonesia penuh, dan dirancang khusus untuk kebutuhan cetak nyata masyarakat Indonesia—mulai dari surat dinas **F4 (Folio 215 × 330 mm)**, tugas **A4**, foto **A6 (4×6)**, kartu **KTP**, hingga struk **Thermal 58 mm / 80 mm**.

Tanpa bergantung pada layanan cloud atau akun login, Mass Print memproses dokumen langsung di perangkat Android Anda dengan jejak memori yang sangat hemat.

> **Status Rilis Awal (`v0.1.0`):** Versi `0.1.0` saat ini berfokus pada fondasi antarmuka Material 3 adaptif, pratinjau dokumen cerdas, *Smart Guard F4*, filter visual, panduan cetak bolak-balik manual, serta **Mode Printer Simulasi** (Epson L350 & Thermal 58mm). Dukungan driver perangkat keras fisik (USB OTG, Bluetooth, dan Wi-Fi Lokal) mulai diaktifkan bertahap pada tahap berikutnya sesuai [Peta Jalan](ROADMAP.md).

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
- **Filter Visual Pra-Cetak:** Opsi **Hitam-Putih**, **Putihkan Latar** (membersihkan bayangan kertas kusam/foto dokumen), dan pengaturan **Kontras**.
- **Studio Foto & Halaman Web:** Muat berkas foto/dokumen aman lewat pemilih sistem Android tanpa izin penyimpanan berlebih, atau tangkap halaman web ke tata letak siap cetak.
- **Mode Ramah Lansia & Tema Adaptif:** Tersedia opsi tipografi lebih besar, tombol berjarak lega, tema Terang/Gelap/Sistem, dan dukungan Dynamic Color Android 12+.
- **Riwayat Cetak Lokal & Mode Simulasi:** Mencatat riwayat pencetakan di perangkat dan menyediakan profil printer simulasi untuk menguji seluruh alur cetak kapan saja.

---

## Dukungan Protokol Cetak

Arsitektur mesin cetak Mass Print dirancang modular untuk menangani beragam jenis printer rumahan, kantor, percetakan, hingga kasir UMKM:

| Protokol / Transport | Jalur Koneksi | Target Perangkat | Keterangan Implementasi |
| :--- | :--- | :--- | :--- |
| **IPP-over-USB** | USB OTG (Class 7) | Printer modern bersertifikat IPP/Mopria via kabel USB | Komunikasi standar Internet Printing Protocol langsung lewat endpoint USB tanpa driver vendor tertutup |
| **Epson ESC/P2 & ESC/P-R** | USB OTG / Jaringan | Seri Epson L-Series (contoh awal: L350) & inkjet kompatibel | Pengiriman strip raster terkompresi PackBits (360/720 DPI), kontrol margin, serta ejeksi halaman `0C` |
| **Canon IVEC / BJNP** | USB OTG / Wi-Fi Lokal | Seri Canon PIXMA & imageCLASS | Enkapsulasi perintah cetak XML/IVEC via USB serta penemuan dan paket BJNP di jaringan lokal |
| **HP PCL / Brother / SPL** | USB OTG / Wi-Fi Lokal | Printer laser & inkjet HP, Brother, dan Samsung (SPL) | Dukungan bahasa halaman PCL3/PCL5/PCLm serta aliran raster khusus Brother dan SPL |
| **Bluetooth Classic & BLE + Floyd-Steinberg Dithering** | Bluetooth SPP / GATT | Printer struk Thermal 58 mm & 80 mm | Konversi gambar/teks ke bitmap 1-bit tajam memakai algoritma *Floyd-Steinberg Dithering* |
| **Wi-Fi Lokal (`NsdManager`)** | Wi-Fi / LAN Lokal | Printer jaringan mDNS / Bonjour (`_ipp._tcp`) | Penemuan otomatis printer di jaringan Wi-Fi yang sama menggunakan Android `NsdManager` |

> Ingin model printer Anda segera diprioritaskan? Kirim data VID/PID atau informasi seri printer melalui [Formulir Laporan Printer](https://github.com/bimofakot/mass-print/issues/new?template=printer-report.yml).

---

## Arsitektur Sistem

```mermaid
flowchart LR
    A["Sumber Berkas<br/>(Dokumen, Foto, Web, Demo)"] --> B["Pratinjau & Filter Visual<br/>(Smart Guard F4, Kontras, N-up)"]
    B --> C["Mesin Raster & Tata Letak<br/>(Margin, DPI, Strip 256px, Dithering)"]
    C --> D{"Router Protokol &<br/>Profil Driver JSON"}

    D -->|"v0.1.0 Aktif"| S["Mode Simulasi Lokal<br/>(Epson L350 & Thermal 58mm)"]
    D -->|"Tahap USB"| U["USB OTG Class 7<br/>(ESC/P2, IVEC, PCL, IPP-USB)"]
    D -->|"Tahap Nirkabel"| BT["Bluetooth Classic & BLE<br/>(ESC/POS Thermal)"]
    D -->|"Tahap Jaringan"| WF["Wi-Fi Lokal NsdManager<br/>(IPP, ESC/P-R, BJNP)"]
```

---

## Cara Pasang APK untuk Pengguna Awam

Anda tidak perlu mengerti pemrograman untuk mencoba **Mass Print** di ponsel Android:

1. **Unduh APK Resmi:** Buka halaman [Rilis Terbaru Mass Print](https://github.com/bimofakot/mass-print/releases/latest), lalu ketuk berkas bernama `MassPrint-vX.Y.Z.apk` untuk mengunduh.
2. **Verifikasi Keaslian (Opsional):** Jika ingin memastikan berkas tidak rusak atau diubah pihak ketiga, cocokkan nilai SHA-256 berkas unduhan dengan yang tercantum di halaman rilis atau `version.json`.
3. **Izinkan Pemasangan Aplikasi:** Ketuk berkas `.apk` yang selesai diunduh. Jika Android menampilkan pesan *"Demi keamanan, ponsel tidak diizinkan memasang aplikasi tak dikenal"*, ketuk **Pengaturan** → aktifkan **Izinkan dari sumber ini** untuk browser/pengelola berkas Anda, lalu tekan **Kembali**.
4. **Pasang & Jalankan:** Ketuk **Pasang (Install)**, tunggu beberapa detik, lalu buka **Mass Print** dari layar utama HP Anda.
5. **Coba Tanpa Printer Fisik:** Pada versi `0.1.0`, Anda bisa langsung memilih dokumen contoh (Surat Dinas F4, Invoice A4, Foto A6, atau Struk 58 mm) dan mencoba tombol **Cetak** dengan printer simulasi bawaan.

---

## Spesifikasi Teknis

| Komponen | Spesifikasi |
| :--- | :--- |
| **Package ID** | `com.massprint.massbim` |
| **Bahasa Pemrograman** | Pure Kotlin `2.5.0` *(katalog build aktif saat ini berjalan pada jalur Kotlin `2.4.21` yang kompatibel)* |
| **Antarmuka UI** | Jetpack Compose BOM `2026.12.00` / Material 3 `1.5.0` (Edge-to-Edge & Window Size Classes) |
| **Minimum Android** | `minSdk 24` (Android 7.0 Nougat) |
| **Target SDK** | `targetSdk 36` |
| **Compile SDK** | `compileSdk 37` |
| **Target Jejak Memori** | Ringan (`RAM < 15 MB` untuk inti pengelola antrean & raster strip) |
| **Lisensi** | Apache License 2.0 |

---

## Pertanyaan yang Sering Diajukan (FAQ)

<details>
<summary><strong>Apakah Mass Print membutuhkan koneksi internet atau akun login?</strong></summary>
<br />
Tidak. Seluruh pratinjau, penyusunan tata letak, dan komunikasi printer lokal berlangsung langsung di perangkat Anda tanpa perlu login, langganan, atau mengunggah dokumen sensitif ke server luar.
</details>

<details>
<summary><strong>Mengapa v0.1.0 masih menggunakan Mode Simulasi?</strong></summary>
<br />
Rilis <code>0.1.0</code> dibangun sebagai fondasi Tahap 1 untuk mematangkan alur pratinjau kertas Indonesia (seperti F4/Folio), perlindungan potong Smart Guard, panduan bolak-balik manual, dan aksesibilitas ramah lansia terlebih dahulu. Mesin transport fisik (USB OTG, Bluetooth, dan Wi-Fi Lokal) dibuka secara bertahap mulai <code>v0.2.0</code>.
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
