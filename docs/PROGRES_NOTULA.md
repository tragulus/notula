# Progres Notula (fork Trifer Noter) — repo tragulus/notula

## Tahap 1: desain ulang gaya B (Berkas, Rekam, Catatan)

- 11 Des 2026 12.18 WIB: commit cbbd3de di main "Notula 0.1.0 Tahap 1: desain ulang UI gaya B ala Plaud" (sebelum thread ini; penulis tercatat tragulus). Ubah tema, HomeScreen, RecordScreen, DetailScreen, Common, strings, versi 0.1.0, CHANGELOG_NOTULA.md. Mesin transkripsi tidak disentuh.
- 11 Des 12.31 WIB: commit fb72bcc tambah .github/workflows/build-apk.yml. Tiga run (05.31–05.33 UTC) GAGAL di langkah "Set up Android SDK": android-actions/setup-android@v3 mencoba memasang paket 'tools' yang sudah tidak ada (cmdline-tools 16.0, runner ubuntu-26.04). Build Gradle belum pernah jalan, jadi belum tahu apakah kodenya lolos kompilasi.
- 11 Des 12.42 WIB: mockup final tiga layar dibuat (kanvas "Mockup Notula tahap 1", https://claude.ai/artifact/H8dFJvXYLWQhgxjK4MifP2), menunggu persetujuan Tuan. Placeholder tahap lanjut ditandai garis putus-putus: cari (T2), ekspor (T3), label pembicara (T4), Foto/Lokasi/Catatan lapangan (T6).
- Selisih mockup vs kode di main yang perlu disesuaikan setelah setuju: tombol "Selesai & buat notulensi" (kode: "Selesai"), baris tombol lapangan di Rekam, kotak cari di Berkas, tombol Ekspor di Catatan (placeholder).

## Rencana setelah disetujui
1. Branch claude/project-thread-nodnzw dari main.
2. Perbaiki workflow: lewati setup-android (SDK sudah ada di runner) atau setup-android dengan packages kosong, lalu sdkmanager seperti sekarang.
3. Sesuaikan layar dengan mockup, catat di CHANGELOG_NOTULA.md (Apache-2.0).
4. Jalankan build lewat workflow_dispatch di branch, ambil APK debug, PR ke main tragulus/notula (bukan upstream ICR-1).
