package com.nousfercorp.triferNoter.refine

/** Pilihan model di kartu Rapikan. Murni Kotlin, diuji di JVM (RefineChoiceTest). */
object RefineChoice {
    const val TINYASR = "tinyasr"
    const val MEDIUM = "medium"
    const val TURBO = "turbo"

    /** Urutan tampil di kartu: yang disarankan dulu. */
    val MODELS = listOf(MEDIUM, TURBO, TINYASR)

    /** Merapikan hasil TinyASR dengan TinyASR lagi memberi hasil yang hampir sama, jadi tidak ditawarkan. */
    fun available(model: String, transcriptSource: String?): Boolean =
        model != TINYASR || transcriptSource != TINYASR

    /** Model yang benar-benar dijalankan untuk transkrip ini bila Pengaturan menyimpan [setting]. */
    fun effective(setting: String, transcriptSource: String?): String =
        if (available(setting, transcriptSource)) setting else MEDIUM

    /**
     * Waktu proses per menit audio: ukuran di HP ini bila ada, selain itu angka dari log HP nyata (medium 0,57 untuk
     * rekaman panjang, turbo 1,13–1,25). TinyASR belum punya angka HP, jadi null dan tidak ada perkiraan yang dikarang.
     */
    fun factor(model: String, measured: Float?): Float? = measured ?: when (model) {
        MEDIUM -> 0.6f
        TURBO -> 1.2f
        else -> null
    }

    fun minutes(durationMs: Long, factor: Float): Int = (durationMs / 60_000f * factor).toInt().coerceAtLeast(1)
}
