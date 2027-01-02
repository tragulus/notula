package id.tragulus.kerani.speakers

import id.tragulus.kerani.asr.Doubts
import id.tragulus.kerani.asr.WordTimes
import id.tragulus.kerani.data.db.Segment

/**
 * Potong segmen yang memuat lebih dari satu suara. Mesin transkripsi sering menyambung pertanyaan dan jawabannya dengan
 * koma; tanpa ini seluruh kalimat ikut suara terbanyak dan penanyanya hilang.
 *
 * Diukur 2 Jan 2027 pada 11 rapat AMI: waktu bicara yang salah orang 16% → 6,5% (dengan gema dan bising 22% → 15%).
 */
object SpeakerTurns {
    /** Giliran yang lebih pendek dari ini ("iya", "oh gitu") tetap di kalimat sekitarnya. */
    const val MIN_WORDS = 3
    const val MIN_MS = 1_000L

    private const val SNAP_WORDS = 4
    private const val ASIDE_WORDS = 6
    private const val JOIN_MS = 700L

    private class Run(val speaker: Int, val from: Int, var to: Int)

    /** Potongan-potongan [s] berikut pembicaranya; satu potongan bila tidak ada pergantian atau waktu katanya tidak ada. */
    fun split(s: Segment, spans: List<SpeakerSpan>): List<Pair<Segment, Int?>> {
        val whole = listOf(s to SpeakerLabeler.speakerFor(spans, s.startMs, s.endMs))
        if (s.edited) return whole
        val near = spans.filter { it.endMs > s.startMs && it.startMs < s.endMs }
        if (near.distinctBy { it.speaker }.size < 2) return whole
        val starts = WordTimes.of(s.text, s.wordTimes)?.map { s.startMs + it } ?: return whole
        fun end(i: Int) = maxOf(starts[i], starts.getOrNull(i + 1) ?: s.endMs)

        // Suara tiap kata. Saat dua orang bicara bersamaan, yang sedang bicara dianggap meneruskan.
        val who = arrayOfNulls<Int>(starts.size)
        var prev: Int? = null
        for (i in starts.indices) {
            // Jeda sesudah kata bukan bagian dari kata itu.
            val mid = (starts[i] + minOf(end(i), starts[i] + 600)) / 2
            val on = near.filter { mid >= it.startMs && mid < it.endMs }
            who[i] = if (on.any { it.speaker == prev }) prev else on.maxByOrNull { it.endMs - it.startMs }?.speaker
            prev = who[i] ?: prev
        }
        for (i in 1 until who.size) if (who[i] == null) who[i] = who[i - 1]
        for (i in who.size - 2 downTo 0) if (who[i] == null) who[i] = who[i + 1]
        if (who.isEmpty() || who[0] == null) return whole

        var runs = runs(who)
        while (runs.size > 1) {
            val k = runs.indices.minByOrNull { runs[it].to - runs[it].from }!!
            val short = runs.indices.filter {
                runs[it].to - runs[it].from < MIN_WORDS || end(runs[it].to - 1) - starts[runs[it].from] < MIN_MS
            }
            if (short.isEmpty()) break
            val r = runs[if (k in short) k else short.first()]
            val at = runs.indexOf(r)
            val into = listOfNotNull(runs.getOrNull(at - 1), runs.getOrNull(at + 1)).maxByOrNull { it.to - it.from }!!
            for (i in r.from until r.to) who[i] = into.speaker
            runs = runs(who)
        }
        if (runs.size == 1) return listOf(s to runs[0].speaker)

        val words = words(s)
        return runs.mapIndexed { n, r ->
            val start = if (n == 0) s.startMs else starts[r.from]
            s.copy(id = if (n == 0) s.id else 0, startMs = start, endMs = if (n == runs.lastIndex) s.endMs else starts[r.to])
                .holding(words.subList(r.from, r.to), starts.subList(r.from, r.to)) to r.speaker
        }
    }

    /**
     * Rapikan batas giliran menurut kalimatnya, sesudah [split]. Batas suara sering meleset beberapa kata:
     * - sisipan pendek di tengah kalimat orang lain, tanpa tanda baca dan tanpa jeda, ikut kalimat itu;
     * - batas yang jatuh paling jauh [SNAP_WORDS] kata dari akhir kalimat digeser ke sana.
     * Jumlah dan urutan potongan tetap. Suntingan pengguna tidak disentuh.
     */
    fun tidy(pieces: List<Pair<Segment, Int?>>): List<Pair<Segment, Int?>> {
        val segs = pieces.map { it.first }.toMutableList()
        val who = pieces.map { it.second }.toMutableList()
        fun joined(i: Int) = segs[i + 1].startMs - segs[i].endMs < JOIN_MS
        fun count(r: Run) = (r.from until r.to).sumOf { WordTimes.words(segs[it].text).size }

        val runs = ArrayList<Run>()
        for (i in who.indices) {
            val last = runs.lastOrNull()
            if (last != null && who[last.from] == who[i]) last.to = i + 1 else runs += Run(who[i] ?: -1, i, i + 1)
        }
        for (k in 1 until runs.size - 1) {
            val (a, b, c) = Triple(runs[k - 1], runs[k], runs[k + 1])
            val speaker = who[a.to - 1] ?: continue
            if (who[b.from] == null || speaker != who[c.from] || (b.from until b.to).any { segs[it].edited }) continue
            if (!(a.to - 1 until b.to).all { joined(it) } || count(b) > ASIDE_WORDS) continue
            val midway = listOf(a.to - 1, b.to - 1).all { segs[it].text.trim().lastOrNull()?.isLetterOrDigit() == true } &&
                listOf(b.from, c.from).all { segs[it].text.trim().firstOrNull()?.isUpperCase() == false }
            if (midway) for (i in b.from until b.to) who[i] = speaker
        }

        for (i in 0 until segs.size - 1) {
            val a = segs[i]
            val b = segs[i + 1]
            if (who[i] == null || who[i + 1] == null || who[i] == who[i + 1] || a.edited || b.edited || !joined(i)) continue
            val wa = words(a)
            val wb = words(b)
            if (wa.isEmpty() || wb.isEmpty() || endsSentence(wa.last().first)) continue
            // Mesin biasanya memulai segmen baru di tiap kalimat, jadi sisa kalimatnya sering satu potongan utuh:
            // cukup ganti pembicaranya. Potongan yang berdiri sendiri di antara orang lain bisa jawaban sungguhan.
            val inA = (1 until wa.size).any { endsSentence(wa[it - 1].first) }
            val inB = (1 until wb.size).any { endsSentence(wb[it - 1].first) }
            if (wa.size <= SNAP_WORDS && !inA && i > 0 && who[i - 1] == who[i] && endsSentence(segs[i - 1].text.trim())) {
                who[i] = who[i + 1]
                continue
            }
            if (wb.size <= SNAP_WORDS && !inB && endsSentence(wb.last().first) && who.getOrNull(i + 2) == who[i + 1]) {
                who[i + 1] = who[i]
                continue
            }
            val ta = WordTimes.of(a.text, a.wordTimes)?.map { a.startMs + it } ?: continue
            val tb = WordTimes.of(b.text, b.wordTimes)?.map { b.startMs + it } ?: continue
            val back = (1..SNAP_WORDS).firstOrNull { it < wa.size && endsSentence(wa[wa.size - it - 1].first) }
            val ahead = (1..SNAP_WORDS).firstOrNull { it < wb.size && endsSentence(wb[it - 1].first) }
            if (back == null && ahead == null) continue
            val cut = wa.size + if (ahead == null || (back != null && back <= ahead)) -back!! else ahead
            val w = wa + wb
            val t = ta + tb
            segs[i] = a.copy(endMs = t[cut]).holding(w.subList(0, cut), t.subList(0, cut))
            segs[i + 1] = b.copy(startMs = t[cut]).holding(w.subList(cut, w.size), t.subList(cut, w.size))
        }
        return segs.zip(who)
    }

    private fun endsSentence(word: String) = word.trimEnd('"', '”', '\'', ')').lastOrNull() in setOf('.', '?', '!')

    /** Kata-kata [s] dengan keyakinannya: 0 bila ditandai meragukan. */
    private fun words(s: Segment): List<Pair<String, Float>> {
        val marks = Doubts.marks(s.text, s.doubts)
        return WordTimes.words(s.text).map { w ->
            s.text.substring(w) to if (marks.any { it.start <= w.last && it.end > w.first }) 0f else 1f
        }
    }

    private fun Segment.holding(words: List<Pair<String, Float>>, starts: List<Long>) = copy(
        text = words.joinToString(" ") { it.first },
        doubts = Doubts.of(words),
        wordTimes = WordTimes.encode(starts, startMs),
    )

    private fun runs(who: Array<Int?>): List<Run> {
        val out = ArrayList<Run>()
        for ((i, w) in who.withIndex()) {
            val last = out.lastOrNull()
            if (last != null && last.speaker == w) last.to = i + 1 else out += Run(w!!, i, i + 1)
        }
        return out
    }
}
