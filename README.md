# VortexCleaner

**VortexCleaner** adalah aplikasi pembersih & manajer penyimpanan Android modern berbasis **Kotlin, Jetpack Compose, Material 3 (True AMOLED Dark Mode)** dengan dukungan hybrid **Root (libsu)**, **Shizuku IPC (ADB UID 2000)**, serta akses **Standard (All Files Access)** untuk Memori Internal dan Kartu SD Eksternal.

> **Copyright © 2026 DvnPpy.** Hak Cipta Dilindungi.

---

## Fitur Utama (v2.3.0-STABLE)

- **Penjelajah Penyimpanan ala WizTree & Indeks Bulanan**
  - Menghitung ukuran folder secara live non-blocking (Internal & SD Card) dengan bar proporsi pemakaian ruang.
  - Header opsi ringkas yang dapat di-minimize (`Ciutkan` / `Opsi`) serta tampilan nama file & folder yang detail multi-baris.
  - **Pilih, Hapus, dan Pindahkan File maupun Folder** (Mode Otomatis Mirror Struktur Rapi atau Tujuan Manual ke Internal / Kartu SD / SAF / Shizuku).
  - **Kunci Folder (Whitelist Rekursif):** mengunci folder otomatis melindungi seluruh subfolder dan file di dalamnya dari hapus, pindah, maupun pilih otomatis.
- **Pindai Mendalam dengan Checklist & Multi-Memori**
  - Pilih target penyimpanan (Campuran, Internal, atau SD Card) dan checklist langkah pemindaian sesuai kebutuhan.
  - Mendukung penghapusan/pemindahan paralel dengan animasi progres real-time meskipun pemindaian sedang berjalan.
- **Duplikat Persis & Media Serupa (pHash)**
  - Deteksi duplikat 2-tahap (Partial MD5 4KB + Full Hash) & foto serupa 2D DCT 64-bit Perceptual Hash.
  - Pilihan seleksi cepat: **Pilih Otomatis Cerdas**, **Pilih Terlama**, **Pilih Terbaru**, **Pilih Terbesar**, dan **Pilih Terkecil**.
- **Pindai Penggunaan Aplikasi**
  - Membaca ukuran APK, Data, dan Cache tiap aplikasi (dilengkapi panduan buka Setelan Terbatas Samsung One UI & bypass otomatis via Shizuku/Root).
- **Pembaruan Wajib Otomatis via GitHub Releases**
  - Aplikasi memeriksa rilis terbaru di `https://github.com/DvnPpy/VortexCleaner/releases/latest`.
  - Jika tersedia versi yang lebih baru di GitHub Releases, aplikasi akan menampilkan notifikasi dan dialog pembaruan wajib beserta tombol unduh langsung APK.

---

## Cara Membangun APK

```bash
./gradlew assembleRelease
```

Hasil APK otomatis dinamai sesuai nama aplikasi dan nomor versi:
- `app/build/outputs/apk/release/VortexCleaner-v2.3.0-STABLE.apk`

## Cara Merilis Update ke Pengguna (GitHub Releases)

1. Naikkan `versionCode` dan `versionName` di `app/build.gradle.kts` (misalnya `2.4.0-STABLE`).
2. Jalankan `./gradlew assembleRelease` untuk menghasilkan `VortexCleaner-v2.4.0-STABLE.apk`.
3. Buka GitHub → **Releases** → **Draft a new release**:
   - **Tag version:** `v2.4.0`
   - **Upload asset:** lampirkan file `VortexCleaner-v2.4.0-STABLE.apk`
   - Klik **Publish release**.
4. Semua pengguna yang menjalankan versi lama akan otomatis menerima notifikasi dan dialog wajib update saat membuka aplikasi.

---

## Lisensi & Hak Cipta

Copyright © 2026 **DvnPpy**. Dirilis di bawah [MIT License](LICENSE).
