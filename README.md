# KeepLife

Aplikasi produktivitas Android berbasis Kotlin dan Jetpack Compose.

## Status versi 0.1.0
- Navigasi lima tab: Beranda, Tugas, Kalender, Catatan, Kebiasaan.
- Tambah, tandai selesai, dan hapus tugas.
- Penyimpanan tugas lokal menggunakan SharedPreferences.

**Belum tersedia:** kalender interaktif, catatan, pelacakan kebiasaan, pengingat, prioritas/deadline, backup/restore, dan database Room. Tab fitur tersebut masih berupa tampilan awal.

## Build APK
GitHub Actions membangun APK setiap push ke `main`, atau melalui Actions > Android Build > Run workflow.
APK debug diunggah sebagai artifact bernama `KeepLife-debug` setelah build berhasil.

## Teknologi
Kotlin, Jetpack Compose, Material 3, Android Gradle Plugin 8.7.3.
