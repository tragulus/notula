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

        val words = WordTimes.words(s.text)
        val marks = Doubts.marks(s.text, s.doubts)
        return runs.mapIndexed { n, r ->
            val a = words[r.from].first
            val text = s.text.substring(a, words[r.to - 1].last + 1)
            val start = if (n == 0) s.startMs else starts[r.from]
            s.copy(
                id = if (n == 0) s.id else 0,
                startMs = start,
                endMs = if (n == runs.lastIndex) s.endMs else starts[r.to],
                text = text,
                doubts = Doubts.of(
                    (r.from until r.to).map { i ->
                        val w = words[i]
                        s.text.substring(w) to if (marks.any { it.start <= w.last && it.end > w.first }) 0f else 1f
                    },
                ),
                wordTimes = WordTimes.encode(starts.subList(r.from, r.to), start),
            ) to r.speaker
        }
    }

    private fun runs(who: Array<Int?>): List<Run> {
        val out = ArrayList<Run>()
        for ((i, w) in who.withIndex()) {
            val last = out.lastOrNull()
            if (last != null && last.speaker == w) last.to = i + 1 else out += Run(w!!, i, i + 1)
        }
        return out
    }
}
