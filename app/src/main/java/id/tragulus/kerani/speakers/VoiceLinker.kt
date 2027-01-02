package id.tragulus.kerani.speakers

/**
 * Satukan suara-suara dari semua jendela menjadi orang. Semua suara dilihat sekaligus sesudah jendela terakhir, dan dua
 * kelompok baru disatukan bila rata-rata kemiripan seluruh anggotanya cukup. Cara lama menempelkan tiap suara baru ke
 * rata-rata berjalan: di ruangan bising sidik suara orang berbeda saling mendekat, lalu semuanya terseret jadi satu.
 *
 * Diukur 2 Jan 2027 dengan WeSpeaker CAM++ pada rapat AMI (asli, bising, bergema): disetel di 6 rapat, 14,7% → 10,2%
 * waktu bicara salah orang; di 5 rapat lain 17,3% → 12,5%.
 *
 * Batas penyatuannya mengikuti rekaman. Ruangan dan letak HP bisa membuat semua suara terdengar mirip: di satu rekaman
 * lapangan, suara orang berbeda 0,7 dan orang yang sama 0,92, sehingga batas tetap 0,65 menyatukan semuanya. Dengan
 * keadaan itu ditiru pada rapat AMI, salah orang turun dari 30–35% ke ±13%; rekaman biasa tidak berubah.
 */
object VoiceLinker {
    /** Rata-rata kemiripan minimal supaya dua kelompok suara dianggap satu orang; lihat [threshold]. */
    const val LINK_THRESHOLD = 0.65f
    private const val ABOVE_TYPICAL = 0.07f
    private const val BELOW_SAME = 0.1f
    private const val LONG_MS = 8_000L
    private const val WINDOW_MS = 180_000L

    /** Orang dengan total bicara di bawah [MIN_SHARE] (10 sampai 30 detik) digabung ke yang paling mirip. */
    const val MIN_SHARE = 0.03
    private const val MAX_WEIGHT_SEC = 20f

    class People(val of: IntArray, val centroids: Map<Int, FloatArray>, val before: Int, val threshold: Float = LINK_THRESHOLD)

    /**
     * Batas untuk rekaman ini: sedikit di atas kemiripan rata-rata semua suara, tetapi tetap di bawah kemiripan orang
     * yang sama (padanan terbaik tiap suara di jendela lain). Tidak pernah di bawah [LINK_THRESHOLD].
     */
    private fun threshold(voices: List<FloatArray>, dur: LongArray, window: LongArray): Float {
        val long = voices.indices.filter { dur[it] >= LONG_MS }.takeIf { it.size >= 3 }
            ?: voices.indices.sortedByDescending { dur[it] }.take(3)
        if (long.size < 2) return LINK_THRESHOLD
        val all = ArrayList<Float>()
        val best = ArrayList<Float>()
        for (i in long) {
            var top = -1f
            for (j in long) if (i != j) {
                val s = Embeddings.cosine(voices[i], voices[j])
                if (i < j) all += s
                if (window[i] != window[j] && s > top) top = s
            }
            if (top > -1f) best += top
        }
        best.sort()
        val same = if (best.isEmpty()) 0.8f else (best[(best.size - 1) / 2] + best[best.size / 2]) / 2
        return maxOf(LINK_THRESHOLD, minOf(same - BELOW_SAME, all.average().toFloat() + ABOVE_TYPICAL))
    }

    fun link(spans: List<SpeakerSpan>, voices: List<FloatArray>): People {
        val n = voices.size
        val of = IntArray(n) { it }
        if (n == 0) return People(of, emptyMap(), 0)
        val dur = LongArray(n)
        val window = LongArray(n)
        for (s in spans) {
            dur[s.speaker] += (s.endMs - s.startMs).coerceAtLeast(0L)
            window[s.speaker] = s.startMs / WINDOW_MS
        }
        val limit = threshold(voices, dur, window)
        val w = FloatArray(n) { (dur[it] / 1000f).coerceIn(0.1f, MAX_WEIGHT_SEC) }
        val weight = w.copyOf()
        val sum = Array(n) { i -> FloatArray(n) { j -> if (i == j) 0f else Embeddings.cosine(voices[i], voices[j]) * w[i] * w[j] } }
        val alive = BooleanArray(n) { true }

        fun absorb(keep: Int, drop: Int) {
            for (k in 0 until n) {
                sum[keep][k] += sum[drop][k]
                sum[k][keep] = sum[keep][k]
            }
            weight[keep] += weight[drop]
            dur[keep] += dur[drop]
            alive[drop] = false
            for (k in 0 until n) if (of[k] == drop) of[k] = keep
        }

        while (true) {
            var bi = -1
            var bj = -1
            var best = limit
            for (i in 0 until n) if (alive[i]) for (j in i + 1 until n) if (alive[j]) {
                val s = sum[i][j] / (weight[i] * weight[j])
                if (s > best) {
                    best = s
                    bi = i
                    bj = j
                }
            }
            if (bi < 0) break
            absorb(bi, bj)
        }
        val before = alive.count { it }

        fun centroid(p: Int): FloatArray {
            val c = FloatArray(voices[0].size)
            for (i in 0 until n) if (of[i] == p) for (x in c.indices) c[x] += voices[i][x] * w[i]
            return Embeddings.normalize(c)
        }
        val centroids = (0 until n).filter { alive[it] }.associateWith { centroid(it) }.toMutableMap()
        val minMs = (dur.indices.filter { alive[it] }.sumOf { dur[it] } * MIN_SHARE).toLong().coerceIn(10_000L, 30_000L)
        val (major, crumbs) = centroids.keys.partition { dur[it] >= minMs }
        if (major.isNotEmpty()) for (c in crumbs.sortedBy { dur[it] }) {
            val to = major.maxByOrNull { Embeddings.cosine(centroids.getValue(c), centroids.getValue(it)) }!!
            absorb(to, c)
            centroids.remove(c)
            centroids[to] = centroid(to)
        }
        return People(of, centroids, before, limit)
    }
}
