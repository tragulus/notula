# Progres Notula (fork Trifer Noter) — repo tragulus/notula

## Tahap 1: desain ulang gaya B (Berkas, Rekam, Catatan)

- 11 Des 2026 12.18 WIB: commit cbbd3de di main "Notula 0.1.0 Tahap 1: desain ulang UI gaya B ala Plaud" (sebelum thread ini; penulis tercatat tragulus). Ubah tema, HomeScreen, RecordScreen, DetailScreen, Common, strings, versi 0.1.0, CHANGELOG_NOTULA.md. Mesin transkripsi tidak disentuh.
- 11 Des 12.31 WIB: commit fb72bcc tambah .github/workflows/build-apk.yml. Tiga run (05.31–05.33 UTC) GAGAL di langkah "Set up Android SDK": android-actions/setup-android@v3 mencoba memasang paket 'tools' yang sudah tidak ada (cmdline-tools 16.0, runner ubuntu-26.04). Build Gradle belum pernah jalan, jadi belum tahu apakah kodenya lolos kompilasi.
- 11 Des 12.42 WIB: mockup final tiga layar dibuat (kanvas "Mockup Notula tahap 1", https://claude.ai/artifact/H8dFJvXYLWQhgxjK4MifP2), menunggu persetujuan Tuan. Placeholder tahap lanjut ditandai garis putus-putus: cari (T2), ekspor (T3), label pembicara (T4), Foto/Lokasi/Catatan lapangan (T6).
- Selisih mockup vs kode di main yang perlu disesuaikan setelah setuju: tombol "Selesai & buat notulensi" (kode: "Selesai"), baris tombol lapangan di Rekam, kotak cari di Berkas, tombol Ekspor di Catatan (placeholder).

- 11 Des 12.43 WIB: Tuan setuju mockup ("Ok lanjut notula").
- 11 Des: branch claude/project-thread-nodnzw, PR #1 ke main (https://github.com/tragulus/notula/pull/1). Layar disesuaikan dengan mockup; tempat fitur tahap lanjut bergaris putus-putus dan nonaktif ("Segera").
- Build gagal karena 3 hal, semua sudah diperbaiki: (1) setup-android memasang paket 'tools' yang sudah dihapus -> packages: ''; (2) paket 'platforms;android-37' tidak ada, namanya sekarang 'platforms;android-37.0' -> dibiarkan diunduh Gradle; (3) gradlew tanpa izin eksekusi -> chmod di git dan di workflow.
- 11 Des 12.58 WIB: build APK debug BERHASIL (run 48723754606, artifact notula-debug-apk ±22 MB, berlaku sampai 10 Jan 2027).

## Berikutnya
- Tuan cek tampilan di HP (unduh artifact dari halaman run, ekstrak ZIP, pasang APK).
- Setelah cek visual oke: Tuan merge PR #1, lalu tahap 2 (kamus istilah + pencarian), mockup dulu.
