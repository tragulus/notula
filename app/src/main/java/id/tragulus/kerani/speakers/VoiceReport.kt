package id.tragulus.kerani.speakers

/**
 * Angka untuk menyetel pemisahan pembicara tanpa audio: kemiripan tiap pasang suara dan kapan tiap suara terdengar.
 * Hanya ditulis ke log oleh APK uji. Sidik suaranya sendiri dan isi transkrip tidak ikut.
 */
object VoiceReport {
    private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"

    /** Kemiripan -0,2..1 dalam satu huruf (langkah ±0,02). */
    fun code(similarity: Float): Char = DIGITS[((similarity + 0.2f) / 1.2f * 61).let(Math::round).coerceIn(0, 61)]

    /** "mirip": baris ke-i berisi kemiripan suara i dengan suara 0..i-1. "kapan": suara:mulai+lama dalam 0,1 detik. */
    fun lines(name: String, state: LabelerState): List<String> = listOf(
        "ukur $name mirip n=${state.voices.size} " + state.voices.indices.drop(1).joinToString("/") { i ->
            (0 until i).joinToString("") { j -> code(Embeddings.cosine(state.voices[i], state.voices[j])).toString() }
        },
        "ukur $name kapan " + state.spans.joinToString(" ") { "${it.speaker}:${it.startMs / 100}+${(it.endMs - it.startMs) / 100}" },
    )
}
