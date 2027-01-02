package id.tragulus.kerani.refine

import id.tragulus.kerani.asr.Doubts
import id.tragulus.kerani.asr.WordTimes
import id.tragulus.kerani.asr.HallucinationFilter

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
 * pilihan yang sama: "MODE|dariMs|sampaiMs|mesin". Mesin = id model Rapikan saat diantrekan
 * ("tinyasr"/"medium"/"turbo"), supaya resume tidak berganti mesin di tengah jalan hanya karena
 * Pengaturan berubah. Format lama (tanpa mesin, atau hanya nama mode) tetap terbaca; mesin kosong
 * berarti ikuti Pengaturan saat proses berjalan.
 */
object RefineExtra {
    fun encode(mode: String?, range: RefineRange?, engine: String? = null): String {
        val base = if (range == null) mode.orEmpty() else "${mode.orEmpty()}|${range.fromMs}|${range.toMs}"
        return if (engine.isNullOrBlank()) base else if (range == null) "$base|||$engine" else "$base|$engine"
    }

    fun mode(extra: String): String? = extra.substringBefore('|').takeIf { it.isNotBlank() }

    fun range(extra: String): RefineRange? {
        val p = extra.split('|')
        if (p.size < 3) return null
        val from = p[1].toLongOrNull() ?: return null
        val to = p[2].toLongOrNull() ?: return null
        return if (to > from) RefineRange(from, to) else null
    }

    fun engine(extra: String): String? = extra.split('|').getOrNull(3)?.takeIf { it.isNotBlank() }
}

/**
 * Rencana titik simpan Rapikan TinyASR (file pass). Titik simpan memakai format
 * Checkpoints.Refine yang sama dengan Whisper, tetapi satuannya detik audio:
 * chunkCount = total detik yang diumpankan, next = detik yang sudah aman
 * terwakili segmen tersimpan. Resume mengumpankan ulang mulai [resumeFromMs]
 * (akhir segmen terakhir tersimpan), jadi kalimat di perbatasan tidak hilang;
 * potongan hasil umpan ulang yang berakhir sebelum titik itu adalah duplikat
 * dan dibuang [isDuplicate].
 */
object TinyRefinePlan {
    /** Awal umpan ulang saat resume: akhir segmen terakhir, atau awal rentang bila belum ada segmen. */
    fun resumeFromMs(savedSegmentEndsMs: List<Long>, rangeFromMs: Long): Long =
        maxOf(rangeFromMs, savedSegmentEndsMs.maxOrNull() ?: rangeFromMs)

    /** Potongan dari sesi resume (waktu absolut) yang sudah terwakili segmen tersimpan. */
    fun isDuplicate(pieceStartMs: Long, pieceEndMs: Long, resumeFromMs: Long): Boolean =
        pieceEndMs <= resumeFromMs || pieceStartMs < resumeFromMs - OVERLAP_TOLERANCE_MS

    /** Kunci titik simpan: mesin + rentang, supaya titik simpan Whisper tidak dipakai TinyASR dan sebaliknya. */
    fun checkpointKey(engine: String, range: RefineRange?): String =
        engine + "|" + (range?.let { "${it.fromMs}|${it.toMs}" } ?: "semua")

    private const val OVERLAP_TOLERANCE_MS = 500L
}

/** Satu kalimat hasil penggabungan potongan mentah file pass TinyASR. */
data class TinySentence(val startMs: Long, val endMs: Long, val text: String, val doubts: String = "", val wordTimes: String = "")

/**
 * Penggabung potongan mentah file pass TinyASR menjadi kalimat.
 *
 * tinyasr_file_next mengembalikan potongan per kata/frasa sangat pendek
 * (terukur 789 potongan untuk audio 11 menit), jadi tanpa penggabungan
 * transkrip tampil dan diekspor satu kata per baris. Potongan digabung
 * berurutan sampai salah satu batas tercapai:
 * - tanda akhir kalimat (. ? ! …) pada potongan terakhir,
 * - jeda hening antar-potongan >= [gapMs] (ganti pembicara/giliran biasanya
 *   berjeda lebih lama dari jeda di dalam kalimat),
 * - durasi kalimat mencapai [maxMs], supaya monolog tanpa tanda baca tetap
 *   terpotong sebanding segmen Whisper.
 *
 * Hanya kalimat yang sudah selesai yang dikeluarkan [add]/[flush]; kalimat
 * yang sedang digabung tidak pernah masuk titik simpan. Resume karena itu
 * mengumpankan ulang dari akhir kalimat terakhir tersimpan dan kalimat
 * perbatasan terdekode ulang utuh — tidak hilang, tidak terduplikasi.
 * Murni Kotlin, diuji di JVM (RefineTuningTest).
 */
class TinySentenceMerger(
    private val gapMs: Long = GAP_MS,
    private val maxMs: Long = MAX_MS,
) {
    private var startMs = 0L
    private var endMs = 0L
    private val text = StringBuilder()
    private val words = ArrayList<Pair<String, Float>>()
    private val starts = ArrayList<Long>()

    val pending: Boolean get() = text.isNotEmpty()

    /** Umpankan satu potongan mentah; mengembalikan kalimat yang selesai karenanya (0..2). */
    fun add(pieceText: String, pieceStartMs: Long, pieceEndMs: Long, sure: Float = 1f): List<TinySentence> {
        val piece = pieceText.trim()
        if (piece.isEmpty()) return emptyList()
        val done = ArrayList<TinySentence>(2)
        if (pending && (pieceStartMs - endMs >= gapMs || pieceEndMs - startMs > maxMs)) {
            flush()?.let { done += it }
        }
        // Tanda baca lepas menempel ke kata sebelumnya, jadi bukan kata baru.
        val glued = pending && piece.first() in ",.!?;:%)]}"
        if (!pending) startMs = pieceStartMs else if (!glued) text.append(' ')
        repeat(WordTimes.words(piece).size - if (glued) 1 else 0) { starts += pieceStartMs }
        text.append(piece)
        words += piece to sure
        endMs = maxOf(endMs, pieceEndMs)
        if (endsSentence(piece)) flush()?.let { done += it }
        return done
    }

    /** Keluarkan kalimat yang sedang digabung, atau null bila tidak ada atau hanya karangan mesin. */
    fun flush(): TinySentence? {
        if (!pending) return null
        val sentence = TinySentence(startMs, endMs, text.toString(), Doubts.of(words), WordTimes.encode(starts, startMs))
        words.clear()
        starts.clear()
        text.setLength(0)
        startMs = 0
        endMs = 0
        // Potongannya per kata, jadi frasa karangan baru bisa dikenali sesudah kalimatnya utuh.
        return sentence.takeUnless { HallucinationFilter.isVideoClosing(it.text) }
    }

    private fun endsSentence(piece: String): Boolean {
        val tail = piece.trimEnd('"', '\'', ')', ']', '”', '’')
        if (tail.isEmpty()) return false
        val last = tail.last()
        if (last == '?' || last == '!' || last == '…') return true
        if (last != '.') return false
        // Singkatan dan inisial ("Dr.", "Prof.", "A.") bukan akhir kalimat.
        val word = tail.dropLast(1).takeLastWhile { it.isLetter() }.lowercase()
        return word.length > 1 && word !in ABBREVIATIONS
    }

    companion object {
        /** Jeda hening minimum yang dianggap batas kalimat/giliran. */
        const val GAP_MS = 1_200L
        /** Durasi maksimum satu segmen kalimat. */
        const val MAX_MS = 30_000L
        private val ABBREVIATIONS = setOf(
            "dr", "prof", "ir", "drs", "dra", "hj", "no", "jl", "dkk", "dll", "dsb",
            "etc", "mr", "mrs", "ms", "st", "vs", "fig", "al",
        )
    }
}
