<div align="center">

<img src="situs/icon.svg" alt="Logo Kerani" width="96">

# Kerani

### Rekam rapat dan kuliahmu. Teksnya muncul saat itu juga.

Aplikasi Android gratis dan **sumber terbuka** untuk **merekam dan mencatat rapat, kuliah, atau presentasi berbahasa Indonesia**.<br>
Transkripsi langsung (live) berjalan **di HP-mu sendiri, tanpa internet**.<br>
**Tanpa akun. Tanpa iklan. Tanpa pelacak.**

<p><i>Suaramu diolah di HP. Rekaman hanya berpindah kalau kamu sendiri yang mengirim, membagikan, atau memasangkan komputermu.</i></p>

[![Rilis](https://img.shields.io/github/v/release/tragulus/notula?filter=android-v*&label=rilis&color=147E82)](https://github.com/tragulus/notula/releases)
![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)
![Arsitektur](https://img.shields.io/badge/arm64--v8a-24292F)
![Offline](https://img.shields.io/badge/transkripsi-offline-147E82)
[![Lisensi](https://img.shields.io/badge/lisensi-Apache--2.0-147E82)](LICENSE)

[![Unduh APK](https://img.shields.io/badge/Unduh%20APK-147E82?style=for-the-badge&logo=android&logoColor=white)](https://github.com/tragulus/notula/releases)

**[Bahasa Indonesia](#bahasa-indonesia)** · **[English](#english)** · **[Spesifikasi](#spesifikasi)** · **[Kredit](#kredit-dan-lisensi)**

</div>

<a id="bahasa-indonesia"></a>

## Catatan rapat tanpa mengetik

Untuk rapat kantor, kuliah dosen, dan presentasi yang terlalu cepat untuk dicatat. Tekan rekam, dan teks muncul saat orang bicara. Setelah selesai, kirim transkripnya ke aplikasi AI favoritmu untuk dirangkum.

| Fitur | Keterangan |
| :--- | :--- |
| **Rekam sampai 3 jam** | Rekaman berjalan di latar belakang dengan notifikasi, tetap aman walau layar mati. Bisa dijeda, dan ada penanda waktu. |
| **Teks langsung, tanpa internet** | Mesin suara berjalan di HP, jadi audiomu tidak diunggah untuk ditranskripsi. |
| **Rapikan** | Opsional, dinyalakan di Pengaturan: transkrip dibuat ulang dengan model Whisper. Hasilnya belum tentu lebih tepat. |
| **Impor file audio** | Punya rekaman dari aplikasi lain? Impor, dan aplikasi menyalinnya jadi teks seperti rekaman biasa. |
| **Koreksi seperlunya** | Ketuk satu kalimat untuk memperbaiki salah dengar. Koreksimu tidak tertimpa saat Rapikan dijalankan lagi. |
| **Kirim ke AI** | Pilih templat (ringkasan kuliah, notulen rapat, butir tindakan, perintah buatanmu sendiri, atau teks polos) dan kirim langsung ke aplikasi AI di HP-mu. Teks panjang dipecah otomatis. |
| **Sinkron dengan komputer** | Opsional. Pasangkan HP dengan Kerani di Mac, Windows, atau Linux lewat kode QR, lalu rekaman dan transkrip tersinkron lewat Wi-Fi yang sama, tanpa internet. |

**Terdeteksi otomatis:** aplikasi mencari semua aplikasi di HP yang bisa menerima teks, lalu menandai mana yang AI (ChatGPT, Claude, Gemini, DeepSeek, Copilot, Meta AI, NotebookLM, dan sejenisnya). Aplikasi AI yang belum dikenali bisa kamu sematkan lewat **Lainnya…**

## Tampilan

<table>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/beranda_terang.webp" alt="Beranda dengan daftar rekaman dikelompokkan menurut tanggal, mode terang"><br><sub><b>Beranda</b><br>Rekaman per tanggal, dengan progres Rapikan</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/rekam_gelap.webp" alt="Layar rekam dengan gelombang suara dan transkrip live, mode gelap"><br><sub><b>Rekam</b><br>Gelombang suara dan teks live, tanpa internet</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/detail_terang.webp" alt="Layar detail rekaman dengan alat Rapikan, penanda, transkrip per pembicara, dan pemutar"><br><sub><b>Detail</b><br>Pemutar, Rapikan, penanda, dan transkrip berwaktu</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/kirim_gelap.webp" alt="Layar Kirim ke AI dengan pilihan templat, mode gelap"><br><sub><b>Kirim ke AI</b><br>Pilih templat, lalu salin atau bagikan ke aplikasi AI</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/kosong_terang.webp" alt="Tampilan awal saat belum ada rekaman"><br><sub><b>Pertama kali</b><br>Mulai merekam atau impor file audio</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/tentang_gelap.webp" alt="Layar Tentang dan kredit berisi spesifikasi dan lisensi, mode gelap"><br><sub><b>Tentang dan kredit</b><br>Spesifikasi, lisensi, dan kredit komponen</sub></td>
  </tr>
</table>

<sub>Tangkapan layar memakai data contoh, bukan rekaman nyata. Aplikasi mengikuti mode terang atau gelap sistem.</sub>

<a id="pasang"></a>

## Pasang

1. Unduh berkas `.apk` rilis **Kerani Android** terbaru dari [halaman rilis](https://github.com/tragulus/notula/releases).
2. Buka berkasnya. Android akan meminta izin **memasang dari sumber ini**, izinkan sekali untuk aplikasi yang kamu pakai membukanya.
3. Buka **Kerani**, beri izin **mikrofon** dan **notifikasi**.
4. Saat pertama dibuka, setujui unduhan model bahasa (Indonesia dan Inggris) dan model pembicara (±107 MB, sekali saja, sebaiknya lewat Wi-Fi). Sesudah itu semuanya berjalan offline.

<details>
<summary>Muncul peringatan "aplikasi tidak dikenal" atau Play Protect?</summary>

Aplikasi ini belum diterbitkan di Play Store, jadi Android memperlakukannya sebagai aplikasi dari luar toko. APK ditandatangani dengan kunci rilis Kerani. Pastikan kamu mengunduhnya dari halaman rilis repositori ini, lalu pilih **Tetap pasang**.

</details>

### Cara pakai

1. **Rekam.** Ketuk tombol rekam di Beranda. Teks muncul langsung, dan kamu bisa menjeda atau memberi penanda.
2. **Selesai.** Ketuk berhenti. Catatan tersimpan dan bisa dibuka kapan saja, lengkap dengan pemutar audio.
3. **Rapikan (opsional).** Nyalakan di Pengaturan bila ingin membandingkan dengan model Whisper. Unduhan modelnya (±820 MB) hanya sekali.
4. **Kirim ke AI.** Ketuk **Kirim ke AI**, pilih templat, lalu pilih aplikasi AI yang terpasang.

<a id="spesifikasi"></a>

## Spesifikasi

| | |
| :--- | :--- |
| **Sistem** | Android 10 (API 29) atau lebih baru |
| **Prosesor** | ARM 64-bit (`arm64-v8a`). Perangkat 32-bit dan x86 tidak didukung |
| **Bahasa** | Transkripsi Indonesia, Inggris, dan Melayu. Antarmuka Indonesia atau Inggris |
| **Batas rekam** | 3 jam per rekaman |
| **Format audio** | WAV 16 kHz mono, ±115 MB per jam |
| **Transkripsi live** | Di perangkat, tanpa internet. Model TinyASR ±35 MB per bahasa, diunduh sekali |
| **Rapikan** | Opsional, dinyalakan di Pengaturan. Model Whisper ±820 MB diunduh sekali. Hanya muncul di HP dengan CPU yang mendukung |
| **Memori (RAM)** | Rapikan dengan Whisper butuh tambahan ±850 MB. HP dengan RAM 4 GB atau kurang bisa tidak stabil |
| **Ruang simpan** | ±51 MB aplikasi, ±107 MB model bahasa dan pembicara, ditambah rekaman. Model Rapikan ±820 MB bila dipakai |
| **Izin** | Mikrofon, notifikasi, dan internet. Lokasi, kamera, dan pemasangan pembaruan hanya diminta saat fiturnya dipakai |
| **Diuji pada** | Samsung Galaxy S23 Ultra (SM-S918B). Perangkat lain belum diuji |

### Batasan yang perlu kamu tahu

- **Akurasi tergantung suara.** Kualitas mikrofon, jarak, dan kebisingan berpengaruh. Nama orang dan istilah asing sering salah dengar, jadi periksa bagian penting.
- Kata yang mesin kurang yakin diberi garis titik-titik; kata tanpa garis pun tetap bisa salah.
- Sesi sangat panjang membuat HP hangat dan menguras baterai. Uji beban penuh 3 jam di banyak perangkat **belum dilakukan**.
- Hasil transkripsi bisa memuat kesalahan. Jangan jadikan satu-satunya sumber untuk keputusan penting.

## Privasi

- Audio dan transkrip **diproses dan disimpan di HP ini**. Tidak ada akun, iklan, atau analitik.
- Internet dipakai untuk **mengunduh model** (dari Hugging Face), dan untuk **memeriksa pembaruan** (dari GitHub) saat kamu mengetuk Cek Pembaruan.
- Data keluar dari HP **hanya lewat tindakanmu**: Kirim ke AI, mengekspor atau membagikan berkas, atau memasangkan HP dengan komputermu. Setelah dipasangkan, rekaman dan transkrip tersinkron otomatis lewat Wi-Fi yang sama dan dienkripsi di antara kedua perangkat.
- Teks yang kamu kirim ke aplikasi AI tunduk pada kebijakan aplikasi itu. Kerani menampilkan pengingat ini sebelum pengiriman pertama.
- Lokasi hanya dibaca saat kamu mengetuk tombol Lokasi.
- Rekaman ditandai notifikasi dan indikator mikrofon, jadi aplikasi tidak merekam diam-diam. **Mintalah izin orang yang suaranya direkam.**

<a id="kredit-dan-lisensi"></a>

## Kredit dan lisensi

Kerani (dulu bernama Notula) adalah fork dari [Trifer Noter](https://github.com/ICR-1/trifer-noter), **© 2026 Nousfercorp**, sumber terbuka di bawah [Apache License 2.0](LICENSE). Kamu boleh memakai, mempelajari, mengubah, dan menyebarkannya sesuai ketentuan lisensi itu. Lihat juga [`NOTICE`](NOTICE) dan layar **Tentang** di dalam aplikasi. Kerani dibuat dan dikembangkan oleh Tragulus Workshop.

Dibangun di atas karya sumber terbuka berikut. Terima kasih kepada para pembuatnya.

| Komponen | Pembuat | Peran | Lisensi |
| :--- | :--- | :--- | :--- |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | k2-fsa | Mesin Kenali pembicara dan mesin live tambahan | Apache-2.0 |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | Microsoft | Penjalan model di perangkat | MIT |
| [whisper.cpp](https://github.com/ggml-org/whisper.cpp) | Georgi Gerganov dan kontributor ggml | Mesin untuk Rapikan | MIT |
| [KleidiAI](https://github.com/ARM-software/kleidiai) | Arm | Hitungan matriks cepat untuk Rapikan | Apache-2.0 |
| [ZXing](https://github.com/zxing/zxing) dan [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded) | Kontributor ZXing, JourneyApps | Pemindai kode QR | Apache-2.0 |
| Android Jetpack | The Android Open Source Project | Tampilan, penyimpanan, navigasi | Apache-2.0 |
| Kotlin dan Coroutines | JetBrains | Bahasa dan pemrosesan latar | Apache-2.0 |

### Model yang dipakai

Model tidak ikut di dalam APK. Aplikasi mengunduhnya dari Hugging Face.

| Model | Pembuat | Peran | Lisensi |
| :--- | :--- | :--- | :--- |
| [TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) | Telegram Messenger | Mesin dan model transkripsi bawaan, pemenggalan paragraf, deteksi bahasa. Dilatih terutama dengan [YODAS v3](https://huggingface.co/datasets/espnet/yodas3) (ESPnet, CC BY 3.0) | Apache-2.0 |
| [Silero VAD](https://github.com/snakers4/silero-vad) | Silero Team | Mendeteksi bagian yang berisi suara orang | MIT |
| [pyannote segmentation 3.0](https://huggingface.co/pyannote/segmentation-3.0) | Hervé Bredin dan pyannote (CNRS) | Memisahkan giliran bicara. Versi ONNX oleh k2-fsa | MIT |
| [WeSpeaker CAM++](https://github.com/wenet-e2e/wespeaker) | WeSpeaker | Sidik suara pembicara. Dilatih dengan data VoxCeleb, dikonversi ke ONNX | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [PengChengStarling](https://huggingface.co/stdo/PengChengStarling) | PengCheng Lab | Mesin live tambahan (opsional). Versi ONNX oleh k2-fsa | Apache-2.0 |
| [Whisper](https://github.com/openai/whisper) medium dan large-v3-turbo | OpenAI | Rapikan (opsional). Versi ggml oleh whisper.cpp | MIT |
| [Qwen3 4B](https://huggingface.co/Qwen) | Qwen, Alibaba Cloud | Catatan rapat di aplikasi komputer (opsional). GGUF oleh Unsloth | Apache-2.0 |
| [Gemma 3 4B](https://huggingface.co/google/gemma-3-4b-it) | Google DeepMind | Catatan rapat di aplikasi komputer (opsional). GGUF oleh bartowski | [Gemma Terms of Use](https://ai.google.dev/gemma/terms) |

Komponen di atas tetap berada di bawah lisensinya masing-masing. Teks lisensi untuk komponen dan model di HP dapat dibaca di dalam aplikasi, di bawah **Tentang → Lihat teks lisensi**.

## Untuk pengembang

Kode sumber terbuka, jadi kamu bisa membangunnya sendiri. Persyaratannya:

- Android Studio (memakai JDK bawaannya), compileSdk 37, minSdk 29, target 36
- NDK 28.2 dan CMake 3.22.1 (whisper.cpp dibangun di dalam aplikasi, hanya `arm64-v8a`)

```bash
# Windows (PowerShell): pakai JDK bawaan Android Studio
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
./gradlew.bat :app:testDebugUnitTest :app:assembleDebug

# Build rilis (butuh keystore.properties milikmu sendiri; kunci penandatangan resmi tidak ikut repositori)
./gradlew.bat :app:assembleRelease :app:bundleRelease
```

### Kontribusi

Isu dan *pull request* dipersilakan. Pemilik repositori yang menentukan perubahan mana yang digabungkan. Dengan mengirim kontribusi, kamu setuju kontribusimu dilisensikan di bawah Apache License 2.0.

Dokumen lain: [`docs/benchmark.md`](docs/benchmark.md) (pemilihan mesin suara).

---

<a id="english"></a>

## English

**Kerani** is a free, open-source Android app that records meetings, lectures and presentations in **Indonesian, English and Malay** and transcribes them **live, on your device, offline**. When you are done, send the transcript to the AI app of your choice for a summary. No account, no ads, no trackers.

- **Record up to 3 hours** with a foreground notification, pause and bookmarks.
- **Live on-device transcription** (TinyASR). Audio is not uploaded for transcription; data leaves the phone only when you send or share it, or pair it with your own computer over Wi-Fi.
- **Refine** (optional) re-transcribes with a local Whisper model. Results are not always more accurate.
- **Import audio files**, **edit** any sentence, and **send to AI** with templates. AI apps installed on your phone are detected automatically.

**Screenshots** are in the *Tampilan* section above (sample data).

**Requirements:** Android 10+, 64-bit ARM, and about 160 MB of storage for the app and its language and speaker models, plus recordings. The optional Whisper model adds about 820 MB. Verified only on the Samsung Galaxy S23 Ultra (SM-S918B).

**Install:** download the APK from the [latest release](https://github.com/tragulus/notula/releases), allow installing from this source, and accept the language and speaker model download on first launch (about 107 MB).

**License:** Kerani is a fork of [Trifer Noter](https://github.com/ICR-1/trifer-noter), copyright © 2026 Nousfercorp, open source under the Apache License 2.0. Third-party components remain under their own licenses (see the tables above). Kerani is made and developed by Tragulus Workshop.

---

<div align="center">
<sub>Kerani, berbasis karya <b>Nousfercorp</b></sub>
</div>
