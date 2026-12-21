# GeminiSpace — Multi-Account Google Gemini Container

Aplikasi Android ringan untuk menjalankan hingga **8 akun Google Gemini terpisah** secara aman tanpa root, berbasis **Isolated Multi-Process WebView Container** (`WebView.setDataDirectorySuffix`).

## Fitur Utama
- **8 Slot Akun Terisolasi Total:** Setiap slot berjalan di proses terpisah (`:slot1` s.d. `:slot8`) dengan penyimpanan cookie, cache, dan sesi login yang benar-benar terpisah.
- **Anti-Blokir Login Google:** Sanitasi User-Agent otomatis + dukungan popup OAuth.
- **Upload File & Akses Mikrofon/Kamera:** Mendukung pilih banyak file sekaligus dan fitur suara/kamera Gemini.
- **Auto-Freeze & Freeze Manual:** Mematikan proses slot secara otomatis saat di latar belakang agar konsumsi RAM kembali ke 0 MB.
- **App Lock (Global & Per-Slot):** Perlindungan Sidik Jari / Wajah / PIN perangkat.
- **Shortcut Home Screen, Mode Desktop, Hapus Cache & Reset Akun per Slot.**

## Cara Build APK Otomatis di GitHub Actions
1. Ekstrak seluruh isi file ZIP ini ke root repositori GitHub kamu (pastikan folder `.github/workflows/build-apk.yml` berada di root repo).
2. Push ke branch `main` (atau jalankan manual dari tab **Actions** -> **Build GeminiSpace APK** -> **Run workflow**).
3. Setelah build selesai (status hijau), unduh **GeminiSpace-Debug-APK** pada bagian **Artifacts**.
4. Ekstrak dan instal `app-debug.apk` di perangkat Android (Android 9.0+).
