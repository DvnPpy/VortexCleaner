# VortexCleaner

**VortexCleaner** adalah aplikasi pembersih & manajer penyimpanan Android modern berbasis **Kotlin, Jetpack Compose, Material 3 (True AMOLED Dark Mode)** dengan dukungan hybrid **Root (libsu)**, **Shizuku IPC (ADB UID 2000)**, serta akses **Standard (All Files Access)** untuk Memori Internal dan Kartu SD Eksternal.

> **Dikembangkan oleh DvnPpy** • **Copyright © 2026 DvnPpy.** Hak Cipta Dilindungi.

---

## Download APK Siap Pasang (1 Klik — Tanpa Ribet)

[![Download APK v2.4.0-STABLE](https://img.shields.io/badge/DOWNLOAD%20APK-VortexCleaner--v2.4.0--STABLE.apk%20(2.26%20MB)-00E5FF?style=for-the-badge&logo=android&logoColor=black)](https://github.com/DvnPpy/VortexCleaner/raw/main/releases/VortexCleaner-v2.4.0-STABLE.apk)

| File APK | Versi | Ukuran | Link Download Langsung |
| :--- | :---: | :---: | :--- |
| **`VortexCleaner-v2.4.0-STABLE.apk`** | `v2.4.0-STABLE` | ~2.26 MB | [**Unduh Langsung (1 Klik)**](https://github.com/DvnPpy/VortexCleaner/raw/main/releases/VortexCleaner-v2.4.0-STABLE.apk) |
| Halaman Rilis & Arsip Versi | Terbaru | — | [**Buka GitHub Releases**](https://github.com/DvnPpy/VortexCleaner/releases) |

### Cara Download & Pasang di HP Android
1. **Ketuk tombol biru `DOWNLOAD APK`** atau klik [**Unduh Langsung (1 Klik)**](https://github.com/DvnPpy/VortexCleaner/raw/main/releases/VortexCleaner-v2.4.0-STABLE.apk) di atas — file `VortexCleaner-v2.4.0-STABLE.apk` akan langsung terunduh ke HP Anda tanpa perlu login GitHub.
2. Buka file `VortexCleaner-v2.4.0-STABLE.apk` dari folder **Download / Unduhan** di HP Anda.
3. Jika muncul peringatan izin instalasi dari browser/file manager, pilih **Izinkan dari sumber ini**, lalu ketuk **Instal / Pasang**.
4. *(Opsional)* Untuk fitur pembersihan penuh `/Android/data` (seperti Telegram/WhatsApp) dan bypass Setelan Terbatas Samsung, aktifkan **Shizuku** atau **Root**.

---

## Fitur Utama (v2.4.0-STABLE)

- **Beranda & Distribusi Kategori Dinamis**
  - **Distribusi Kategori (WizTree)** otomatis mengikuti target penyimpanan **Pindai Terakhir** secara default, dengan opsi cepat beralih antara **Pindai Terakhir**, **Campuran**, **Internal**, dan **SD Card**.
- **Penjelajah Penyimpanan ala WizTree & Filter Ukuran Cepat**
  - Menghitung ukuran folder secara live non-blocking (Internal & SD Card) dengan bar proporsi pemakaian ruang.
  - Filter ukuran file besar lengkap: **`>10 MB`**, **`>50 MB`**, **`>100 MB`**, dan **`>1 GB`**.
  - Header opsi ringkas yang dapat di-minimize (`Ciutkan` / `Opsi`) serta tampilan nama file & folder detail multi-baris.
  - **Pilih, Hapus, dan Pindahkan File maupun Folder** (Mode Otomatis Mirror Struktur Rapi atau Tujuan Manual ke Internal / Kartu SD / SAF / Shizuku).
  - **Kunci Folder (Whitelist Rekursif):** mengunci folder otomatis melindungi seluruh subfolder dan file di dalamnya dari hapus, pindah, maupun pilih otomatis.
- **Pengaturan Rapi, Whitelist Berkategori & Riwayat Terkelola**
  - **Whitelist Berkategori** (Folder Whitelist + kategori File Gambar/Video/Audio/Dokumen/APK/dll.) yang **tertutup secara default** agar tampilan rapi.
  - **Riwayat Pemindaian** menampilkan 1 pemindaian terbaru secara langsung dan menyusun riwayat terdahulu dalam kategori lipat (**maksimal 20 riwayat tersimpan otomatis**).
  - Kartu **Perkenalan Developer (DvnPpy)** dan pengecekan **Pembaruan Wajib GitHub** otomatis.
- **Pindai Mendalam dengan Checklist & Multi-Memori**
  - Pilih target penyimpanan (Campuran, Internal, atau SD Card) dan checklist langkah pemindaian sesuai kebutuhan.
  - Mendukung penghapusan/pemindahan paralel dengan animasi progres real-time meskipun pemindaian sedang berjalan.
- **Duplikat Persis & Media Serupa (pHash)**
  - Deteksi duplikat 2-tahap (Partial MD5 4KB + Full Hash) & foto serupa 2D DCT 64-bit Perceptual Hash.
  - Pilihan seleksi cepat: **Pilih Otomatis Cerdas**, **Pilih Terlama**, **Pilih Terbaru**, **Pilih Terbesar**, dan **Pilih Terkecil**.
- **Pindai Penggunaan Aplikasi**
  - Membaca ukuran APK, Data, dan Cache tiap aplikasi (dilengkapi panduan buka Setelan Terbatas Samsung One UI & bypass otomatis via Shizuku/Root).

---

## Cara Membangun APK Sendiri (Developer)

```bash
./gradlew assembleRelease
```

Hasil APK otomatis dinamai sesuai nama aplikasi dan nomor versi:
- `app/build/outputs/apk/release/VortexCleaner-v2.4.0-STABLE.apk`

## Cara Merilis Update Wajib ke Pengguna (GitHub Releases)

1. Naikkan `versionCode` dan `versionName` di `app/build.gradle.kts` (misalnya `2.5.0-STABLE`).
2. Jalankan `./gradlew assembleRelease` untuk menghasilkan `VortexCleaner-v2.5.0-STABLE.apk`.
3. Salin APK baru ke folder `releases/` dan perbarui link download di `README.md`, lalu `git push`.
4. Buka GitHub → **Releases** → **Draft a new release**:
   - **Tag version:** `v2.5.0`
   - **Upload asset:** lampirkan file `VortexCleaner-v2.5.0-STABLE.apk`
   - Klik **Publish release**.
5. Semua pengguna yang memakai versi lama akan otomatis menerima notifikasi dan dialog wajib update saat membuka aplikasi.

---

## Lisensi & Hak Cipta

Copyright © 2026 **DvnPpy**. Dirilis di bawah [MIT License](LICENSE).
