# Panduan Berkontribusi di Mass Print

Terima kasih telah meluangkan waktu untuk ikut membangun **Mass Print** bersama **Massbim Dev**! Setiap bentuk kontribusi sangat kami hargai—mulai dari pelaporan bug, usulan fitur, perbaikan dokumentasi berbahasa Indonesia, hingga penambahan profil driver printer baru.

Anda bebas menulis laporan Issue maupun Pull Request (PR) menggunakan **Bahasa Indonesia** yang sopan ataupun **Bahasa Inggris**.

---

## Cara Berkontribusi

### 1. Melaporkan Printer Baru, Bug, atau Ide Fitur
Gunakan formulir Issue yang sudah tersedia agar informasi teknis langsung lengkap:
- **Laporan Printer Baru:** Gunakan template `printer-report.yml` jika printer Anda belum terdaftar atau membutuhkan penyesuaian profil (VID/PID, ukuran kertas, margin, atau protokol).
- **Laporan Bug:** Gunakan template `bug_report.yml` dan sertakan versi aplikasi, tipe HP Android, serta langkah untuk mereproduksi masalah.
- **Permintaan Fitur:** Gunakan template `feature_request.yml` untuk mengusulkan peningkatan antarmuka atau alur cetak.

### 2. Menambahkan Profil Driver Printer Baru
Untuk menambah dukungan printer baru ke registri awal:
1. Buat berkas profil JSON di `drivers/profiles/<merek>_<seri>.json` (contoh acuan: `drivers/profiles/epson_l350.json`) berisi `vendorId`, `productId`, `protocolFamily`, opsi DPI, margin (mm), `stripHeightPx`, kompresi, dan `ejectByte`.
2. Daftarkan entri baru tersebut ke `drivers/drivers-index.json`.
3. Validasi sintaks JSON agar tidak ada koma berlebih atau tipe data yang salah.

### 3. Berkontribusi Kode Android (Kotlin & Jetpack Compose)
1. **Fork** repositori ini lalu buat branch baru dari `main` dengan nama deskriptif:
   - `feat/nama-fitur` untuk fitur baru
   - `fix/ringkasan-perbaikan` untuk perbaikan bug
   - `driver/merek-model` untuk profil atau modul driver printer
   - `docs/ringkasan` untuk pembaruan dokumentasi
2. Pastikan proyek berhasil dikompilasi dan diuji sebelum membuka PR:
   ```bash
   ./gradlew assembleDebug testDebugUnitTest
   ```
3. Jaga konsistensi kode:
   - Gunakan **Pure Kotlin** dan **Jetpack Compose (Material 3)**.
   - Seluruh teks antarmuka pengguna menggunakan Bahasa Indonesia yang rapi, hangat, dan mudah dipahami.
   - Jangan menyertakan keystore, secret, atau data pribadi ke dalam commit.
   - Jangan mengubah `versionCode` maupun `versionName` di `app/build.gradle.kts` kecuali diminta khusus dalam PR rilis.

---

## Konvensi Pesan Commit

Kami menganjurkan format Conventional Commits sederhana agar catatan perubahan mudah dibaca:
- `feat: ...` — Penambahan fitur baru
- `fix: ...` — Perbaikan bug atau masalah tampilan
- `driver: ...` — Penambahan atau pembaruan profil driver printer
- `docs: ...` — Pembaruan README, peta jalan, atau panduan
- `chore: ...` — Pemeliharaan dependensi atau konfigurasi CI/CD

---

## Lisensi Kontribusi

Dengan mengirimkan Pull Request ke repositori ini, Anda menyetujui bahwa kontribusi Anda dilisensikan di bawah **Apache License 2.0** sesuai berkas [`LICENSE`](LICENSE).

Jika ada pertanyaan lebih lanjut, silakan hubungi **Massbim Dev** melalui [bimo@massbim.my.id](mailto:bimo@massbim.my.id) atau kunjungi [massbim.my.id](https://massbim.my.id).
