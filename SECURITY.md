# Kebijakan Keamanan (Security Policy)

**Massbim Dev** memandang keamanan pengguna dan integritas dokumen cetak sebagai prioritas utama dalam pengembangan **Mass Print** (`com.massprint.massbim`).

---

## Versi yang Didukung

Pembaruan perbaikan keamanan diberikan pada cabang rilis aktif terbaru:

| Versi | Status Dukungan |
| :--- | :--- |
| `0.1.x` | Didukung aktif |
| `< 0.1.0` | Tidak didukung |

---

## Melaporkan Kerentanan Keamanan

**Mohon JANGAN membuka Issue publik** untuk melaporkan celah keamanan, kerentanan penandatanganan APK, kebocoran izin Android, maupun celah pada alur komunikasi USB/Bluetooth/Wi-Fi.

Kirimkan laporan Anda secara privat ke tim keamanan **Massbim Dev**:

- **Email:** [bimo@massbim.my.id](mailto:bimo@massbim.my.id)
- **Subjek yang Disarankan:** `[SECURITY] Mass Print - Ringkasan Singkat Masalah`

Agar penanganan dapat dilakukan dengan cepat, mohon sertakan informasi berikut dalam email Anda:
1. Deskripsi singkat kerentanan dan potensi dampaknya bagi pengguna.
2. Versi aplikasi (`versionName` / `versionCode`) serta versi Android perangkat yang diuji.
3. Langkah reproduksi atau bukti konsep (*Proof of Concept*) secara jelas.

### Target Waktu Tanggapan
- **Konfirmasi penerimaan laporan:** Maksimal `3 × 24 jam` (3 hari kerja).
- **Penilaian awal & rencana perbaikan:** Maksimal `7 hari kalender`.
- Setelah perbaikan dirilis, kami akan mengumumkan catatan pembaruan secara transparan di `CHANGELOG.md` dan memberikan kredit kepada pelapor apabila diinginkan.

---

## Verifikasi Keaslian APK Rilis Resmi

Untuk melindungi perangkat Anda dari APK tiruan yang dimodifikasi pihak tidak bertanggung jawab:
1. Unduh berkas APK hanya dari halaman rilis resmi [github.com/bimofakot/mass-print/releases](https://github.com/bimofakot/mass-print/releases) atau tautan resmi di [massbim.my.id](https://massbim.my.id).
2. Cocokkan nilai **SHA-256** berkas `MassPrint-v<versi>.apk` dengan berkas `.sha256` pada halaman rilis atau kolom `sha256` di [`version.json`](version.json).

Mass Print tidak pernah meminta akun login, data cloud pribadi, maupun izin akses penyimpanan luas di luar berkas yang Anda pilih sendiri untuk dicetak.
