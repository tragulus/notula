package id.tragulus.notula.core

import kotlin.math.sqrt

/** Rentang bicara satu pembicara hasil mesin diarization (indeks mentah). */
data class SpeakerSpan(val startMs: Long, val endMs: Long, val speaker: Int)

/**
 * Pasca-proses diarization murni (tanpa Android), sama dengan perbaikan 0.2.10 di HP:
 * gabung pembicara mirip (kosinus > 0,45), gabung pembicara < 20 dtk total bicara ke
 * pembicara utama terdekat, lalu nomor ulang 1..N menurut urutan pertama bicara.
 * Di Mac dipakai setelah diarization jendela penuh; di HP logika yang sama masih di
 * SpeakerLabeler dan dipindah ke sini bertahap (satu berkas, build APK, lanjut).
 */
object DiarizationPostProcess {
    const val REMERGE_THRESHOLD = 0.45f
    const val MIN_SPEAKER_MS = 20_000L

    fun cosine(a: FloatArray, b: FloatArray): Float {
        val n = minOf(a.size, b.size)
        if (n == 0) return 0f
        var dot = 0.0; var na = 0.0; var nb = 0.0
        for (i in 0 until n) {
            dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]
        }
        if (na == 0.0 || nb == 0.0) return 0f
        return (dot / (sqrt(na) * sqrt(nb))).toFloat()
    }

    /**
     * @param spans rentang bicara dengan indeks pembicara mentah
     * @param centroids sidik suara per indeks mentah (indeks daftar = indeks pembicara)
     * @return spans ternomor ulang 0..N-1 dan centroid sejajar urutan baru
     */
    fun consolidate(
        spans: List<SpeakerSpan>,
        centroids: List<FloatArray>,
    ): Pair<List<SpeakerSpan>, List<FloatArray>> {
        if (spans.isEmpty() || centroids.isEmpty()) return spans to centroids
        val target = IntArray(centroids.size) { it }

        // 1) Gabung pembicara yang sidik suaranya mirip.
        for (i in centroids.indices) {
            if (target[i] != i) continue
            for (j in i + 1 until centroids.size) {
                if (target[j] == j && cosine(centroids[i], centroids[j]) > REMERGE_THRESHOLD) {
                    target[j] = i
                }
            }
        }

        fun root(i: Int): Int {
            var r = i
            while (target[r] != r) r = target[r]
            return r
        }

        // 2) Pembicara dengan total bicara < 20 dtk digabung ke pembicara utama terdekat.
        val duration = LongArray(centroids.size)
        for (s in spans) {
            val r = root(s.speaker)
            if (r in duration.indices) duration[r] += (s.endMs - s.startMs).coerceAtLeast(0L)
        }
        val majors = centroids.indices.filter { root(it) == it && duration[it] >= MIN_SPEAKER_MS }
        if (majors.isNotEmpty()) {
            for (i in centroids.indices) {
                if (root(i) == i && duration[i] < MIN_SPEAKER_MS) {
                    val best = majors.maxByOrNull { cosine(centroids[it], centroids[i]) }
                    if (best != null && best != i) target[i] = best
                }
            }
        }

        // 3) Nomor ulang menurut urutan pertama kali bicara.
        val remapped = spans.map { it.copy(speaker = root(it.speaker)) }.sortedBy { it.startMs }
        val order = remapped.map { it.speaker }.distinct()
        val renumber = order.withIndex().associate { (newIdx, old) -> old to newIdx }
        return remapped.map { it.copy(speaker = renumber.getValue(it.speaker)) } to
            order.map { centroids[it] }
    }

    /** Pembicara untuk rentang [startMs, endMs): tumpang tindih terbesar, atau terdekat (≤1 dtk). */
    fun speakerFor(spans: List<SpeakerSpan>, startMs: Long, endMs: Long): Int? {
        val overlap = HashMap<Int, Long>()
        for (s in spans) {
            val o = minOf(endMs, s.endMs) - maxOf(startMs, s.startMs)
            if (o > 0) overlap[s.speaker] = (overlap[s.speaker] ?: 0L) + o
        }
        overlap.maxByOrNull { it.value }?.let { return it.key }
        val mid = (startMs + endMs) / 2
        return spans.minByOrNull { minOf(kotlin.math.abs(it.startMs - mid), kotlin.math.abs(it.endMs - mid)) }
            ?.takeIf { minOf(kotlin.math.abs(it.startMs - mid), kotlin.math.abs(it.endMs - mid)) <= 1_000 }
            ?.speaker
    }
}
