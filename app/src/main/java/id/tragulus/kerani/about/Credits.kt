package id.tragulus.kerani.about

/** Satu komponen pihak ketiga yang dipakai aplikasi, beserta lisensinya. [licenseRaw] = nama berkas di res/raw. */
data class Credit(
    val name: String,
    val author: String,
    val role: String,
    val license: String,
    val licenseRaw: String,
)

/** Daftar kredit: komponen di dalam aplikasi dan semua model yang diunduhnya. */
object Credits {
    /** Lisensi Trifer Noter sendiri (salinan LICENSE di akar proyek). */
    const val APP_LICENSE = "license_trifer_noter"
    const val MAKER = "Nousfercorp"
    const val APACHE = "license_apache_2_0"
    const val MIT_WHISPER_CPP = "license_mit_whisper_cpp"
    const val MIT_ONNXRUNTIME = "license_mit_onnxruntime"
    const val MIT_OPENAI_WHISPER = "license_mit_openai_whisper"
    const val MIT_PYANNOTE = "license_mit_pyannote"
    const val MIT_SILERO = "license_mit_silero_vad"
    const val CC_BY_4 = "license_cc_by_4_0"

    val ALL: List<Credit> = listOf(
        Credit(
            name = "TinyASR",
            author = "Telegram Messenger",
            role = "Mesin dan model bawaan untuk transkripsi, pemenggalan paragraf, dan deteksi bahasa. Model dilatih terutama dengan data YODAS v3 (ESPnet, CC BY 3.0)",
            license = "Apache License 2.0",
            licenseRaw = APACHE,
        ),
        Credit(
            name = "Silero VAD",
            author = "Silero Team",
            role = "Model pendeteksi bagian yang berisi suara orang",
            license = "MIT License",
            licenseRaw = MIT_SILERO,
        ),
        Credit(
            name = "sherpa-onnx",
            author = "k2-fsa",
            role = "Mesin Kenali pembicara dan mesin transkripsi langsung tambahan",
            license = "Apache License 2.0",
            licenseRaw = APACHE,
        ),
        Credit(
            name = "PengChengStarling",
            author = "PengCheng Lab",
            role = "Model mesin transkripsi langsung tambahan (opsional), dikonversi ke ONNX oleh k2-fsa",
            license = "Apache License 2.0",
            licenseRaw = APACHE,
        ),
        Credit(
            name = "pyannote segmentation 3.0",
            author = "Hervé Bredin dan pyannote (CNRS)",
            role = "Model pemisah giliran bicara untuk Kenali pembicara, dikonversi ke ONNX oleh k2-fsa",
            license = "MIT License",
            licenseRaw = MIT_PYANNOTE,
        ),
        // Kodenya Apache-2.0, tetapi model terlatihnya mengikuti lisensi data VoxCeleb (docs/pretrained.md WeSpeaker).
        Credit(
            name = "WeSpeaker CAM++ (VoxCeleb)",
            author = "WeSpeaker",
            role = "Model sidik suara untuk Kenali pembicara, dilatih dengan data VoxCeleb dan dikonversi ke ONNX",
            license = "Creative Commons Attribution 4.0",
            licenseRaw = CC_BY_4,
        ),
        Credit(
            name = "ONNX Runtime",
            author = "Microsoft",
            role = "Pustaka penjalan model di perangkat",
            license = "MIT License",
            licenseRaw = MIT_ONNXRUNTIME,
        ),
        Credit(
            name = "whisper.cpp",
            author = "Georgi Gerganov dan kontributor ggml",
            role = "Mesin untuk fitur Rapikan",
            license = "MIT License",
            licenseRaw = MIT_WHISPER_CPP,
        ),
        Credit(
            name = "KleidiAI",
            author = "Arm",
            role = "Kernel matriks cepat untuk CPU ARM pada fitur Rapikan",
            license = "Apache License 2.0",
            licenseRaw = APACHE,
        ),
        Credit(
            name = "Whisper",
            author = "OpenAI",
            role = "Model suara untuk fitur Rapikan, dikonversi ke format ggml oleh whisper.cpp",
            license = "MIT License",
            licenseRaw = MIT_OPENAI_WHISPER,
        ),
        Credit(
            name = "Android Jetpack (Compose, Room, Navigation, Lifecycle, Activity, Core)",
            author = "The Android Open Source Project",
            role = "Tampilan, penyimpanan catatan, dan navigasi",
            license = "Apache License 2.0",
            licenseRaw = APACHE,
        ),
        Credit(
            name = "ZXing dan ZXing Android Embedded",
            author = "Kontributor ZXing dan JourneyApps",
            role = "Pemindai kode QR untuk sinkron dengan komputer",
            license = "Apache License 2.0",
            licenseRaw = APACHE,
        ),
        Credit(
            name = "Kotlin dan Kotlin Coroutines",
            author = "JetBrains",
            role = "Bahasa pemrograman dan pemrosesan latar belakang",
            license = "Apache License 2.0",
            licenseRaw = APACHE,
        ),
    )
}
