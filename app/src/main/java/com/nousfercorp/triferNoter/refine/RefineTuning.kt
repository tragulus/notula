package com.nousfercorp.triferNoter.refine

/**
 * Notula 0.2.14: jumlah utas Whisper dipilih dengan mengukur di HP itu sendiri, bukan ditebak.
 *
 * Di HP dengan inti ber-SMT atau yang cepat panas, 4 utas bisa lebih lambat daripada 3 atau 2: utas yang jatuh ke
 * inti lambat atau ke inti kembar (SMT) membuat utas lain menunggu di setiap langkah. Tuner mencoba tiap kandidat
 * bergiliran (agar perubahan suhu mengenai semua kandidat sama rata), memilih yang paling sedikit milidetik per detik
 * audio, lalu menguji ulang secara berkala atau bila kecepatan turun jauh (mis. HP mulai throttling).
 *
 * Murni Kotlin, diuji di JVM (RefineTuningTest).
 */
class ThreadTuner(
    maxThreads: Int,
    minThreads: Int = 2,
    private val samplesPer: Int = 2,
    private val exploitChunks: Int = 40,
) {
    val candidates: List<Int> = (maxThreads.coerceAtLeast(1) downTo minThreads.coerceAtMost(maxThreads).coerceAtLeast(1)).toList()

    private val samples = HashMap<Int, MutableList<Double>>()
    private var exploreIdx = 0
    var exploring = candidates.size > 1
        private set
    var chosen: Int = candidates.first()
        private set
    /** Milidetik proses per milidetik audio (RTF) dari utas terpilih saat dipilih. */
    var chosenRate: Double = 0.0
        private set
    private var sinceChoice = 0
    private val recent = ArrayDeque<Double>()

    fun next(): Int = if (exploring) candidates[exploreIdx % candidates.size] else chosen

    /**
     * Laporkan satu panggilan Whisper. Mengembalikan kalimat log bila ada keputusan baru (pilih atau uji ulang).
     * Potongan sangat pendek tidak dihitung: waktu tetapnya membuat ukuran per detik tidak adil.
     */
    fun report(threads: Int, audioMs: Long, procMs: Long): String? {
        if (audioMs < MIN_AUDIO_MS || procMs <= 0) return null
        val rate = procMs.toDouble() / audioMs
        if (exploring) {
            if (threads != next()) return null
            samples.getOrPut(threads) { mutableListOf() }.add(rate)
            exploreIdx++
            if (exploreIdx < candidates.size * samplesPer) return null
            val med = candidates.associateWith { median(samples[it].orEmpty()) }
            val best = med.minBy { it.value }
            // Hampir sama cepat (selisih < 5%): pilih utas lebih sedikit, HP lebih dingin.
            val pick = candidates.filter { med.getValue(it) <= best.value * 1.05 }.min()
            chosen = pick
            chosenRate = med.getValue(pick)
            exploring = false
            sinceChoice = 0
            recent.clear()
            return "utas dipilih $pick (" + candidates.joinToString { "$it utas RTF ${fmt(med.getValue(it))}" } + ")"
        }
        sinceChoice++
        recent.addLast(rate)
        while (recent.size > 5) recent.removeFirst()
        val slowed = candidates.size > 1 && recent.size >= 5 && median(recent) > chosenRate * 1.5
        if (candidates.size > 1 && (sinceChoice >= exploitChunks || slowed)) {
            val msg = if (slowed) "kecepatan turun (RTF ${fmt(median(recent.toList()))} vs ${fmt(chosenRate)}), uji ulang jumlah utas"
            else "uji ulang jumlah utas berkala"
            restart()
            return msg
        }
        return null
    }

    fun restart() {
        samples.clear()
        exploreIdx = 0
        exploring = candidates.size > 1
        recent.clear()
        sinceChoice = 0
    }

    companion object {
        const val MIN_AUDIO_MS = 4_000L
        fun median(v: Collection<Double>): Double {
            if (v.isEmpty()) return Double.MAX_VALUE
            val s = v.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        }
        fun fmt(d: Double) = "%.2f".format(java.util.Locale.ROOT, d)
    }
}

/** Kecepatan berjalan: RTF dan perkiraan sisa waktu dari audio yang sudah diproses dalam sesi ini. */
class SpeedMeter {
    var audioMs = 0L
        private set
    var procMs = 0L
        private set
    var calls = 0
        private set

    fun add(audio: Long, proc: Long) {
        audioMs += audio
        procMs += proc
        calls++
    }

    val rtf: Double get() = if (audioMs <= 0) 0.0 else procMs.toDouble() / audioMs

    /** Sisa waktu (ms) untuk [remainingAudioMs] audio dengan kecepatan sejauh ini; null bila belum ada ukuran. */
    fun etaMs(remainingAudioMs: Long): Long? = if (audioMs < 20_000) null else (remainingAudioMs * rtf).toLong()
}

/** Notula 0.2.14: bagian rekaman yang dirapikan. null = seluruh rekaman. */
data class RefineRange(val fromMs: Long, val toMs: Long) {
    fun overlaps(startMs: Long, endMs: Long) = startMs < toMs && endMs > fromMs
}

/**
 * Isi tambahan antrean Rapikan (PendingJobs.extra) agar proses yang dilanjutkan setelah aplikasi dimatikan memakai
 * pilihan yang sama: "MODE|dariMs|sampaiMs". Format lama (hanya nama mode) tetap terbaca.
 */
object RefineExtra {
    fun encode(mode: String?, range: RefineRange?): String =
        if (range == null) mode.orEmpty() else "${mode.orEmpty()}|${range.fromMs}|${range.toMs}"

    fun mode(extra: String): String? = extra.substringBefore('|').takeIf { it.isNotBlank() }

    fun range(extra: String): RefineRange? {
        val p = extra.split('|')
        if (p.size < 3) return null
        val from = p[1].toLongOrNull() ?: return null
        val to = p[2].toLongOrNull() ?: return null
        return if (to > from) RefineRange(from, to) else null
    }
}
