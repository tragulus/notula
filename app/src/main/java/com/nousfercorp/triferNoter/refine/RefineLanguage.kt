package com.nousfercorp.triferNoter.refine

import com.nousfercorp.triferNoter.asr.ChunkPlanner
import com.nousfercorp.triferNoter.asr.ChunkRange

/**
 * Bahasa untuk Rapikan Whisper. Dulu selalu Indonesia, sehingga rapat berbahasa Inggris ditulis keliru.
 *
 * Bahasa dikunci untuk seluruh rekaman. Pada mode Otomatis Whisper mendengar beberapa potongan yang tersebar di
 * sepanjang rekaman, bukan hanya awalnya: pembukaan sering berisi salam dalam bahasa lain atau belum ada ucapan.
 *
 * Murni Kotlin, diuji di JVM (RefineLanguageTest).
 */
object RefineLanguage {
    const val INDONESIA = "id"
    const val INGGRIS = "en"

    /** Kode yang ditanyakan ke Whisper. Melayu ikut karena Whisper sering mengira ucapan Indonesia sebagai Melayu. */
    val PROBE_IDS = listOf(INDONESIA, "ms", INGGRIS)

    const val MAX_PROBES = 5
    private const val MIN_PROBES = 3
    private const val SURE = 0.9f

    /**
     * Potongan yang didengarkan, menurut urutan dengar. Rekaman dibagi [MAX_PROBES] bagian dan dari tiap bagian
     * diambil potongan dengan ucapan terbanyak; awal, tengah, dan akhir didahulukan supaya bisa selesai lebih cepat.
     */
    fun probes(chunks: List<ChunkRange>, mask: BooleanArray, minSpeechFrames: Int): List<ChunkRange> {
        val parts = minOf(MAX_PROBES, chunks.size)
        val best = (0 until parts).mapNotNull { p ->
            chunks.subList(chunks.size * p / parts, chunks.size * (p + 1) / parts)
                .map { it to ChunkPlanner.countSpeechFrames(mask, it.startFrame, it.endFrame) }
                .filter { it.second >= minSpeechFrames }
                .maxByOrNull { it.second }?.first
        }
        val first = listOf(0, best.size / 2, best.lastIndex).filter { it in best.indices }.distinct()
        return (first + (best.indices - first.toSet())).map { best[it] }
    }

    /** Peluang Inggris (0..1) dari peluang Whisper per kode di [PROBE_IDS]; null bila tidak terbaca. */
    fun englishShare(probs: FloatArray?): Float? {
        if (probs == null || probs.size != PROBE_IDS.size) return null
        val sum = probs.sum()
        return if (sum > 0f) probs[PROBE_IDS.indexOf(INGGRIS)] / sum else null // NaN juga jatuh ke null
    }

    /** true bila potongan yang sudah didengar sepakat dan yakin, sehingga sisanya tidak perlu. */
    fun settled(shares: List<Float>): Boolean =
        shares.size >= MIN_PROBES && (shares.all { it >= SURE } || shares.all { it <= 1 - SURE })

    /** Keputusan akhir; [fallback] bila tidak ada satu pun potongan yang terbaca. */
    fun decide(shares: List<Float>, fallback: String): String = when {
        shares.isEmpty() -> fallback
        shares.average() > 0.5 -> INGGRIS
        else -> INDONESIA
    }

    /**
     * Kunci titik simpan. Indonesia memakai bentuk lama, sehingga kemajuan dari versi sebelumnya (selalu Indonesia)
     * tetap bisa dilanjutkan untuk rekaman Indonesia dan tidak pernah tercampur ke bahasa lain.
     */
    fun checkpointKey(rangeKey: String, language: String): String =
        if (language == INDONESIA) rangeKey else "$rangeKey#$language"
}
