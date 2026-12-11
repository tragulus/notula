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
- 11 Des 13.01 WIB: PR #1 di-merge ke main oleh Tuan. Berikutnya tahap 2 (kamus istilah + pencarian), mockup dulu.

## Revisi setelah uji di HP (11 Des 13.08 WIB)
- Permintaan Tuan: ganti nama paket, ganti logo, tombol rekam terpotong, tambah Pengaturan.
- Dikerjakan (branch claude/project-thread-nodnzw, belum di-build): navigasi bawah tidak lagi memakai Surface (yang memotong tombol yang dinaikkan) + cincin warna latar; applicationId jadi id.tragulus.notula (namespace kode tetap com.nousfercorp.triferNoter agar JNI tidak berubah). APK baru terpasang terpisah dari yang lama.
- Mockup tambahan di kanvas yang sama: layar Pengaturan (tema Ikuti sistem/Terang/Gelap, model suara, ruang simpan, privasi, tentang) dan 3 pilihan logo (A titik dan baris, B suara jadi teks, C tombol rekam). Menunggu pilihan Tuan.

## 11 Des 2026, lanjutan: logo dan Pengaturan
- Tuan memilih logo 1 "Titik dan baris". Pengaturan dibuat sesuai mockup (tidak ada komentar dari Tuan).
- Commit 7ab096f di claude/project-thread-nodnzw: ikon adaptif baru, AppSettings (tema, pengingat izin), layar Pengaturan dari "Saya", versi 0.1.1 (versionCode 2).
- PR #2 dibuka ke main, menunggu build CI. Berikutnya: beri tautan artifact APK ke Tuan.
- Build PR #2 berhasil (run 48726855274). APK: https://github.com/tragulus/notula/actions/runs/48726855274/artifacts/16492144058 . PR #2 belum di-merge (menunggu Tuan).
- 11 Des 14.01 WIB: Tuan menguji 0.1.1 ("Sudah ok") dan minta merge. PR #2 di-merge ke main (88f67e0). Tahap 1 beserta revisinya selesai; berikutnya Tahap 2 sesuai Konsep Notula (mockup dulu).

## 11 Des 2026: update dari dalam aplikasi (permintaan Tuan)
- Tuan minta Notula bisa update dari aplikasi, "kayak Lokakala". Repo tragulus/lokakala (publik) hanya berisi halaman unduh (GitHub Pages) + workflow .github/workflows/terbitkan.yml: rilis tag v<versi>, aset lokakala-<versi>.apk, SHA-256 di catatan rilis. Kode aplikasi Lokakala tidak ada di repo itu.
- Rencana: workflow rilis Notula (tag v<versi>, notula-<versi>.apk, SHA-256), aplikasi cek api releases/latest saat dibuka dan dari Pengaturan > Pembaruan, titik merah di Saya, tombol Unduh membuka APK di peramban (tanpa REQUEST_INSTALL_PACKAGES).
- Mockup di kanvas (artboard Pembaruan.dc.html, Unduh.dc.html "Sudah versi terbaru").
- MENUNGGU Tuan: izin membuat kunci tanda tangan tetap sebagai secret repo. Tanpa itu update tidak bisa dipasang di atas versi lama. Sekali pasang ulang dibutuhkan (rekaman 0.1.1 tidak ikut).
- 11 Des 14.05 WIB: Tuan setuju membuat kunci tetap ("Ya, buat kuncinya"), tetapi sistem menolak langkah membuat kunci dan secret dari sesi ini. Tidak ada kunci yang dibuat. Tuan diminta membuat sendiri di Mac (keytool, alias notula) dan mengisi secret NOTULA_KEYSTORE_B64 dan NOTULA_KEYSTORE_PASSWORD.
- Kode 0.2.0 (UpdateChecker, lembar pembaruan, titik merah di Saya, rilis.yml, lint checkReleaseBuilds=false) di PR #3; build debug PR lolos (run 48733835447). Menunggu: secret diisi + Tuan bilang merge. Setelah merge, rilis.yml menerbitkan v0.2.0 otomatis (atau jalankan manual lewat workflow_dispatch).
- 11 Des 14.22 WIB: Muse (asisten lain Tuan) push langsung ke main: Notula 0.1.2 dengan menu Cek Pembaruan (update/AppUpdate.kt, unduh + installer Android, REQUEST_INSTALL_PACKAGES, FileProvider). Build main lolos (run 48735722070, artifact 16497360144).
- Fitur pembaruan versi saya di PR #3 dibuang supaya tidak ganda. PR #3 kini hanya berisi rilis.yml (rilis v<versi> + notula-<versi>.apk, dilewati bila secret kunci kosong) dan lint checkReleaseBuilds=false. Menunggu Tuan: secret kunci + izin merge.
- Catatan: build main 88f67e0 (merge PR #2) gagal sekali karena plugin foojay tidak terunduh (gangguan jaringan); build berikutnya lolos.
- 11 Des 14.36 WIB: Muse melaporkan tiga secret kunci sudah diisi di repo. Daftar secret tidak bisa dibaca dari sesi ini (proxy menolak). Rilis.yml masih memakai NOTULA_KEYSTORE_B64 + NOTULA_KEYSTORE_PASSWORD + alias notula. Menunggu Tuan mengirim nama ketiga secret dan aliasnya; sesudah itu sesuaikan, merge PR #3, cek rilis.
- 11 Des 14.40 WIB: secret yang dipakai rilis.yml: NOTULA_KEYSTORE_BASE64 + NOTULA_KEYSTORE_PASSWORD + NOTULA_KEY_ALIAS (alias notula; kata sandi kunci = kata sandi keystore). NOTULA_KEYSTORE_B64 tidak dipakai. PR #3 di-merge (a4e8d91) atas jawaban Tuan. Rilis pertama bertanda tangan: https://github.com/tragulus/notula/releases/tag/v0.1.2 (notula-0.1.2.apk, 53,7 MB). Pasang ulang sekali dibutuhkan (hapus build debug dulu).

## 11 Des 2026: 0.2.0 sekaligus (tahap 2–6, tanpa mockup, atas permintaan Tuan)
- Tuan minta semua tahap dieksekusi langsung tanpa bolak-balik ("Gausah bertahap") dan versi dinaikkan ("Jangan lupa penomoran versi"): 0.2.0, versionCode 4, tag v0.2.0.
- Isi: kamus istilah (live/impor/Rapikan + tawaran simpan koreksi), cari semua rekaman, catatan rapat + tindak lanjut, ekspor DOCX/PDF/Paket AI (.md/.zip), pengenalan pembicara + profil suara (sherpa-onnx pyannote 3.0 + 3D-Speaker, model ±45 MB unduh manual), mode lapangan (foto/lokasi/catatan bertanda menit). DB versi 2 (AutoMigration 1→2).
- URL model pembicara (huggingface.co/csukuangfj/...) tidak bisa dicek dari sesi ini (diblok proxy); diambil dari dokumen sherpa-onnx. Bila unduhan gagal di HP, perlu dicek.
- Detail berkas di CHANGELOG_NOTULA.md bagian 0.2.0. Dikerjakan di branch claude/project-thread-nodnzw, PR ke main, build CI sebagai kompilator.
- 11 Des 18.10 WIB: PR #4 build lolos (run 48769851945), di-merge ke main (7e979f3). Rilis bertanda tangan terbit: https://github.com/tragulus/notula/releases/tag/v0.2.0 (notula-0.2.0.apk, 54,2 MB). Pasang menimpa 0.1.2.
- Pertanyaan Tuan soal model offline: live = sherpa-onnx streaming zipformer 8 bahasa (2025-02-10, ±340 MB), Rapikan = whisper.cpp medium q8_0 (±820 MB). Usul: ganti Rapikan ke large-v3-turbo q5_0 (547 MiB, lebih akurat dan lebih cepat; whisper.cpp bawaan 1.9.5 sudah mendukung). Menunggu jawaban Tuan. Model live dipertahankan (belum ada model streaming bahasa Indonesia yang lebih baik di sherpa-onnx yang bisa dicek).
- 11 Des 18.30 WIB: Tuan minta pilihan model ("Ada opsi pilih model", "bisa jg ada dua dua nya dan user memilih mode"). 0.2.1: medium dan large-v3-turbo bisa terpasang bersamaan; pilih di Pengaturan atau di kartu Rapikan. Rilis v0.2.1 (versionCode 5).
- 11 Des 18.45 WIB: PR #5 lolos build, di-merge (b02ac93). Rilis https://github.com/tragulus/notula/releases/tag/v0.2.1 (notula-0.2.1.apk, 54,2 MB).
- 11 Des 18.50 WIB: Tuan kirim tangkapan layar 0.2.1: galat 'Failed to get field ID for windowShiftRatio' (Kenali pembicara), kartu Rapikan tak terlihat (ada di tab Catatan), label Lokasi/Catatan hilang. Diperbaiki di 0.2.2 (versionCode 6); field JNI dicek dengan membongkar libsherpa-onnx-jni.so.
- 11 Des 19.05 WIB: PR #6 lolos, di-merge. Rilis https://github.com/tragulus/notula/releases/tag/v0.2.2 (notula-0.2.2.apk). Belum diuji di HP: Kenali pembicara dengan model terunduh.
- 11 Des 19.10 WIB: Tuan: 'Gagal ga ada perubahan'. APK v0.2.2 dicek: versionName 0.2.2, kelas konfigurasi berisi windowShiftRatio + computeConfidence, string speakers_failed ada. Menunggu versi di Tentang + tangkapan layar galat baru.
- 11 Des 19.40 WIB: pasang lewat Cek Pembaruan gagal di HP Tuan ('parser did not find any certificates'). APK rilis v0.2.2 utuh dan bertanda tangan v2/v3 (dicek). Dugaan: unduhan updater rusak (sisa .part / tanpa cek). 0.2.3: unduh ulang dari awal + cek ukuran dan tanda tangan + buka halaman rilis bila gagal; tanda tangan v1 ditambahkan. Tuan perlu pasang 0.2.3 sekali lewat peramban (tanpa uninstall).
- 11 Des 19.50 WIB: v0.2.3 terbit (https://github.com/tragulus/notula/releases/tag/v0.2.3), APK dicek: tanda tangan v1 (META-INF/CERT.RSA) dan v2/v3 ada. Tuan pasang lewat peramban sekali.
- 11 Des 20.25 WIB: Tuan sudah 0.2.3 (cek di Pengaturan). Galat merah windowShiftRatio itu sisa 0.2.1: galat hanya dihapus saat proses selesai, sedangkan Kenali pembicara terlihat macet di 0% (kemajuan baru dilaporkan setelah jendela 10 menit pertama selesai). Konfigurasi 0.2.3 diuji dengan pustaka sherpa-onnx 1.13.8 linux (versi sama dengan APK) dan kotlinc 2.2.10: semua field terbaca. Uji jalan penuh dengan model asli tidak bisa di sesi ini (huggingface.co diblok; uji di CI ditolak sistem, tidak diulang).
- Cek Pembaruan gagal "GitHub menjawab HTTP 403": batas API GitHub 60/jam per IP (IP seluler dipakai bersama).
- 0.2.4 (versionCode 8): galat lama dihapus saat mulai; kemajuan per potongan lewat processWithCallback (argumen dan tanda tangan (IIJ)Ljava/lang/Integer; dicek di .so); kerja native di utas sendiri, Batal langsung, batas 10 menit tanpa kemajuan; cek ukuran model; Cek Pembaruan lewat pengalihan halaman releases/latest + ukuran dari Content-Range (HEAD ke aset ditolak 401), API jadi cadangan.
- 11 Des 20.40 WIB: PR #8 lolos build, di-merge (d287e16). Rilis https://github.com/tragulus/notula/releases/tag/v0.2.4 (notula-0.2.4.apk, 54.213.999 byte), dicek: tanda tangan v1 + v2/v3 ada. Tuan pasang sekali lewat peramban (0.2.3 masih memakai API yang kena 403). Belum diuji di HP: Kenali pembicara jalan penuh.
- 11 Des 21.12 WIB: tangkapan layar Tuan: kartu "Mengenali pembicara… 0%" dan galat windowShiftRatio masih ada; Batal tidak menghilangkan kartu ("Tidak hilang"). Versi terpasang belum dikonfirmasi. Status pekerjaan tidak tersimpan di DB (hanya di memori, ImportController), jadi kartu yang tertinggal berarti proses aplikasi masih hidup dengan pekerjaan lama; di 0.2.3 Batal baru berlaku setelah jendela 10 menit selesai, dan kerja native yang sangat lambat/tersangkut membuatnya tidak pernah selesai. Memasang versi baru mematikan proses lama.
- 0.2.5 (versionCode 9): Batal langsung menghapus kartu dan galat lama dari sisi aplikasi; ACTION_CANCEL tanpa proses aktif menutup layanan; geser jendela 0.25, utas 2–4; batas tanpa kemajuan 15 menit.
- 11 Des 21.35 WIB: PR #9 lolos build, di-merge (99a2f08). Rilis https://github.com/tragulus/notula/releases/tag/v0.2.5 (notula-0.2.5.apk, 54.214.006 byte), tanda tangan v1 + v2/v3 dicek. Tuan pasang lewat peramban.
- 11 Des 21.29 WIB: Tuan (kemungkinan 0.2.5): rekaman baru 47 dtk macet "Merapikan… 0%" ±3 menit, Batal "Ga berfungsi". Temuan: (1) Batal Rapikan hanya mengirim intent; bila layanan sedang memuat model/menjalankan whisper, kartu tidak hilang. (2) docs/benchmark.md upstream: large-v3-turbo q5_0 RTF 4,6 di S23 Ultra ("terlalu lambat, tidak dipakai") — usul Turbo di 0.2.1 ("lebih cepat") keliru; Medium q8_0 jauh lebih cepat. Rapikan 47 dtk dengan Turbo bisa >4 menit, kemajuan baru naik setelah potongan pertama selesai.
- 0.2.6 (versionCode 10): Jobs.cancel (kartu hilang langsung, status dipulihkan, layanan diminta berhenti), pembatalan dicatat di ImportController (begin/cancel/isCancelled), Pengaturan > Proses > Hentikan semua proses, penjaga 10 menit di Rapikan (abort whisper), waktu berjalan di kartu, Medium ditandai disarankan dan Turbo "lambat". Tidak bisa diuji dengan model whisper di sesi ini (huggingface.co diblok).
