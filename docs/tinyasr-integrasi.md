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
