# KeepLife

Aplikasi produktivitas Android offline-first berbasis Kotlin, Jetpack Compose, Material 3, dan SQLite.

## Versi
Baseline aplikasi: **0.1.0**. GitHub Actions menambahkan identitas build pada APK secara otomatis. Setiap push ke `main` menjalankan build; jika build berhasil, APK dilampirkan ke GitHub Pre-release.

## Fitur yang tersedia pada implementasi awal
- Lima tab: Home, Tasks, Calendar, Notes, Habits.
- CRUD untuk tugas, catatan, kebiasaan, target, tanggal penting, dan brain dump.
- Tugas memiliki prioritas, tanggal tenggat, pengulangan harian/mingguan/bulanan, dan opsi pengingat.
- Kalender menampilkan agenda harian, mingguan, dan bulanan berdasarkan tanggal acuan yang dapat diubah.
- Ringkasan produktivitas dan hitungan item pada halaman Home.
- Pencarian global pada judul dan isi data.
- Penyimpanan lokal SQLite; data tetap tersedia tanpa koneksi internet.
- Catatan mendukung item checklist yang dapat dicentang.
- Ekspor dan impor seluruh data melalui file JSON.
- Tema terang/gelap.
- Pengingat lokal Android yang dijadwalkan kembali setelah perangkat restart. Android dapat menunda alarm non-exact; ketepatan waktu memerlukan izin exact alarm pada perangkat yang mendukungnya dan izin notifikasi Android 13+.

## Build lokal
1. Pasang JDK 17 dan Android SDK.
2. Buka repository di Android Studio.
3. Sinkronkan Gradle.
4. Jalankan `gradle assembleDebug` atau `gradle assembleRelease`.
5. APK release berada di `app/build/outputs/apk/release/app-release.apk`.

## Distribusi
GitHub Actions otomatis membangun APK release pada push ke `main` dan mengunggahnya sebagai artifact serta aset GitHub Pre-release. APK saat ini ditandatangani dengan debug keystore untuk sideload/testing. **Jangan gunakan tanda tangan ini untuk rilis Play Store**; distribusi resmi membutuhkan keystore produksi yang disimpan sebagai GitHub Actions secrets.

## Catatan
Versi ini merupakan implementasi fungsional tahap awal. Pengingat diatur pada pukul 09.00 untuk tanggal yang dipilih. Kalender mendukung tanggal acuan manual untuk berpindah hari/minggu/bulan; pemilih tanggal visual (date picker), riwayat kebiasaan lengkap per hari, dan sinkronisasi lintas perangkat belum tersedia.
