# KeepLife

KeepLife adalah aplikasi produktivitas Android **offline-first** yang dibuat dengan Kotlin, Jetpack Compose, Material 3, dan SQLite.

## Versi saat ini

**v0.2.0 — Feature Completion**  
APK tersedia melalui [GitHub Releases](https://github.com/orangnoob/keeplife-android/releases/tag/v0.2.0).

## Navigasi utama

Aplikasi menggunakan tiga menu navigasi bawah:
- **Home** — ringkasan produktivitas dan fokus tugas.
- **Library** — Tasks, Calendar, Notes, Habits, Journal, Goals, Important Dates, dan Brain Dump.
- **Settings** — tema, backup/restore, serta preferensi notifikasi.

## Fitur

- Pengelolaan tugas, catatan, checklist, habit, target, tanggal penting, dan brain dump.
- Kalender agenda lokal dengan tampilan bulanan, mingguan, dan harian.
- Riwayat habit tersimpan di SQLite, statistik streak, ringkasan penyelesaian, dan kalender riwayat.
- Reminder dengan pengulangan, pilihan suara, snooze/dismiss, serta penjadwalan ulang setelah restart/perubahan waktu.
- Journal, voice memo, dan photo memo.
- Backup database dan media dalam satu file ZIP; restore mendukung backup JSON lama.
- Tema terang dan gelap.
- Penyimpanan lokal; data utama dapat digunakan tanpa koneksi internet. Sinkronisasi hari libur nasional memerlukan internet.

## Build lokal

1. Siapkan JDK 17 dan Android SDK.
2. Buka repository di Android Studio.
3. Sinkronkan Gradle.
4. Jalankan `gradle assembleDebug` atau `gradle assembleRelease`.
5. APK release berada di `app/build/outputs/apk/release/app-release.apk`.

## GitHub Actions dan distribusi

- Pull request menghasilkan APK preview sebagai Actions Artifact.
- Push ke `main` membangun APK dan menerbitkan GitHub Release sesuai versi workflow.
- APK v0.2.0 saat ini ditandatangani menggunakan **debug keystore** untuk pengujian sideload.
- APK ini belum merupakan build production. Distribusi resmi memerlukan release keystore yang disimpan sebagai GitHub Actions Secrets.
- Jangan pernah menyimpan keystore atau password di repository.

## Status kualitas

Fitur v0.2.0 telah melewati build CI, tetapi pengujian pada perangkat nyata untuk backup/restore, reminder, kompatibilitas Android, performa, dan konsumsi baterai masih diperlukan. Lihat [ROADMAP.md](ROADMAP.md) untuk status pekerjaan menuju v1.0.0.
