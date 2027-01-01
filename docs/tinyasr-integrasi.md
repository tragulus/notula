# Integrasi TinyASR sebagai mesin live alternatif

Status: prototipe teruji di PC (31 Des 2026), belum masuk APK, belum di-push.

## Kenapa
- Model live sekarang: sherpa-onnx Zipformer multibahasa ±340 MB unduhan, WER live 8,8%
  (docs/benchmark.md), perlu patch kunci bahasa Indonesia (IndonesianModel.kt).
- TinyASR model id-ms: unduhan ±30 MB (+VAD 1,9 MB + tinypar 0,7 MB), RAM ±100 MB,
  WER klaim pembuat FLEURS 5,9 / Common Voice 6,3 untuk Indonesia, tanda baca +
  kapital + timestamp per kata bawaan, endpoint/end-of-turn bawaan, context biasing
  untuk kamus istilah. Lisensi Apache-2.0 (model dan library).
- Bila terbukti di HP, unduhan pertama turun ±340 MB -> ±32 MB dan patch
  IndonesianModel tidak diperlukan lagi. Whisper "Rapikan" tetap seperti sekarang.

## Uji prototipe (PC x86-64, VM bersama)
- `cargo build --release --features c-api`: 28 detik, tanpa dependensi.
- Muat model id-ms + VAD: 0,29 detik. Bahasa model: id, ms. Chunk 640 ms.
- Audio uji 17,1 detik (4 suara Indonesia): mode berkas 0,61 detik (28x realtime),
  transkrip persis naskah kecuali "Hmm..." hilang dan "delapan puluh persen" -> "80%".
  Mode streaming (potong 320 ms): commit per kalimat dengan timestamp, partial
  mengoreksi diri ("selama ini" -> "selangkah pun", "masjid" -> "menaraku").

## Cara integrasi (sudah disiapkan di salinan lokal)
- `app/src/main/java/.../asr/TinyAsrEngine.kt` — antarmuka sama dengan StreamingAsr
  (accept PCM16 -> AsrEvent.Partial/Final), JSON peristiwa diurai org.json.
- `app/src/main/java/.../asr/TinyModelStore.kt` — unduh .gz dari Hugging Face
  TelegramMessenger/TinyASR, buka ke models/tinyasr-id (±38 MB di disk).
- `app/src/main/cpp/tinyasr_jni.cpp` + target `kerani_tinyasr` di CMakeLists
  (dilewati bila libtinyasr.a belum ada, build lama tidak rusak).
- `third_party/tinyasr/include/tinyasr.h` + LICENSE.

## Yang masih harus dilakukan
1. Build libtinyasr.a arm64 di CI sebelum Gradle (NDK 28.2 sudah dipasang workflow):
   rustup target add aarch64-linux-android; linker = clang NDK
   (aarch64-linux-android29-clang); cargo build --release --features c-api
   --target aarch64-linux-android; salin ke app/src/main/jniLibs/arm64-v8a/.
   Sumber TinyASR perlu di-vendor (third_party/tinyasr/src) atau di-checkout CI
   pada commit terkunci — jangan ambil "main" tanpa kunci.
2. Pilihan mesin di UI/pengaturan + LiveTranscriber memakai TinyAsrEngine;
   endpoint bawaan TinyASR menggantikan EndpointPolicy/PauseDetector untuk jalur ini.
3. Uji di HP Tuan: WER audio rapat asli vs sherpa, latensi partial, panas/baterai,
   perilaku di CPU tanpa i8mm (TinyASR cek fitur runtime; kernel NEON/dotprod/i8mm).
4. Putuskan: ganti total mesin live, atau TinyASR jadi bawaan dan sherpa dibuang
   (menghemat ±27 MB .so onnxruntime+sherpa di APK dan 340 MB unduhan).

## Risiko
- Proyek muda (versi API 10), satu pengembang; kunci commit dan vendor sumbernya.
- Benchmark WER klaim pembuat di FLEURS/Common Voice, belum tentu sama di rapat
  berisik/jarak jauh. Angka ditulis digit ("80%") — beda gaya dari transkrip sekarang.
- Streaming di PC uji 3,7x realtime (CPU bersama); klaim HP flagship ±39x realtime
  mode berkas. Perlu ukur di HP Tuan.

## Mode bahasa Otomatis (tinylid) — branch feature/tinylid-auto, 1 Jan 2027

- Pilihan bahasa di Pengaturan: **Otomatis / Indonesia / Melayu / Inggris**
  (bawaan tetap Indonesia; Otomatis hanya bila dipilih). Katalog bahasa di
  `TinyModelStore.kt` (`TinyLanguage` + `TinyCatalog`): tiap entri kode bahasa,
  nama tampil, berkas paket, folder, ukuran. Indonesia dan Melayu berbagi
  paket id-ms yang sama. Menambah bahasa = tambah satu entri katalog.
- **Unduhan on-demand**: model bahasa baru diunduh dari server saat bahasa itu
  dipilih di Pengaturan (atau pertama dipakai merekam bila unduhan saat memilih
  gagal/belum sempat). Tidak ada bahasa yang diunduh di depan. Status
  terunduh/belum tampil di Pengaturan.
- Mode Otomatis memakai **tinylid** (pendeteksi bahasa ±3,9 MB unduhan, dari
  pustaka TinyASR yang sama; simbol `tinylid_*` terverifikasi ikut terbangun
  dengan `--features c-api` pada commit terkunci c2e03f2 — tidak perlu naik
  commit). Kandidat deteksi dari katalog (`TinyCatalog.autoCandidates`,
  sekarang Indonesia + Inggris; Melayu sengaja belum ikut karena id/ms mirip
  bunyinya dan paketnya sama).
- Alur rekaman mode Otomatis: audio awal ditampung (antrean yang sudah ada,
  rekaman tidak pernah menunggu), status "Mendeteksi bahasa…", percobaan
  deteksi pada 4 detik audio, tambah 2 detik tiap ragu sampai 10 detik.
  Ambang yakin p ≥ 0,60; di bawah itu / tidak ada ucapan → bahasa manual
  terakhir. Sesudah bahasa terpilih, seluruh buffer diumpankan utuh ke mesin
  dan model tinylid dilepas. Nilai p tiap deteksi dicatat ke ProcessLog.
- Belum terukur: akurasi tinylid id-vs-en pada audio rapat asli (Inggris
  beraksen Indonesia, jarak jauh, berisik) — wajib uji HP sebelum Otomatis
  dijadikan bawaan. Switch bahasa di tengah rekaman belum dikerjakan.
- Langkah berikutnya (arahan Tuan 1 Jan 2027): daftar bahasa yang lebih
  panjang dari katalog paket upstream (38 paket), tetap unduh saat dipilih;
  kandidat Otomatis mengikuti bahasa yang dipilih pengguna/terunduh.
- Rapikan cepat TinyASR (1 Jan 2027, pilihan Tuan): opsi ketiga model Rapikan
  "Sangat cepat" memakai file pass TinyASR (`tinyasr_file_*`, full-context
  beam bawaan 4) atas WAV tersimpan, diumpankan per 5 detik. Bahasa mengikuti
  pilihan TinyASR di Pengaturan (Otomatis = tinylid pada awal rentang audio,
  ambang sama dengan live); model diunduh saat dipakai bila belum ada.
  Context hint = judul rekaman + istilah kamus; kamus tetap diterapkan
  sesudahnya. Titik simpan memakai format Rapikan yang sama dengan satuan
  detik audio dan kunci khusus TinyASR; resume mengumpankan ulang dari akhir
  segmen terakhir. Hasilnya hasil cepat/sementara: penanda sumber per rekaman
  (`refine_source`) membedakannya di Detail, dan Rapikan Whisper
  medium/turbo tetap tersedia menimpanya sebagai kualitas akhir. Kecepatan
  dan akurasi Indonesia file pass belum terukur di HP Tuan.
