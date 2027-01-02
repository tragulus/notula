package id.tragulus.kerani.export

import id.tragulus.kerani.asr.Doubts
import id.tragulus.kerani.data.db.Segment

/** Beberapa segmen berurutan dari satu pembicara, ditampilkan dan diekspor sebagai satu paragraf. */
class TranscriptParagraph(val parts: List<Segment>) {
    private val texts = parts.map { it.text.trim() }

    /** Paragraf sebagai satu segmen: id dan waktu mulai dari bagian pertama, waktu akhir dari bagian terakhir. */
    val merged: Segment = if (parts.size == 1) parts[0] else parts[0].copy(
        endMs = parts.maxOf { it.endMs },
        text = texts.joinToString(" "),
        edited = parts.any { it.edited },
        doubts = "",
        wordTimes = "",
    )

    /** Posisi huruf awal tiap bagian di [merged].text. */
    val offsets: List<Int> = texts.runningFold(0) { at, t -> at + t.length + 1 }.dropLast(1)

    /** Kata meragukan dengan letaknya di [merged].text; [part] segmen asalnya. */
    class Doubt(val part: Segment, val start: Int, val end: Int)

    val doubts: List<Doubt> = parts.flatMapIndexed { i, s ->
        Doubts.marks(texts[i], s.doubts).map { Doubt(s, offsets[i] + it.start, offsets[i] + it.end) }
    }

    /** Daftar baru untuk [Doubt.part] sesudah pengguna menyatakan [d] sudah benar. */
    fun confirm(d: Doubt): String = offsets[parts.indexOf(d.part)].let { at ->
        Doubts.confirm(d.part.text.trim(), d.part.doubts, d.start - at, d.end - at)
    }

    /** Bagian yang memuat huruf ke-[offset]; dipakai supaya ketukan memutar dari kalimat yang diketuk. */
    fun partAt(offset: Int): Segment = parts[offsets.indexOfLast { it <= offset }.coerceAtLeast(0)]

    /**
     * Bagian yang benar-benar tersentuh bila paragraf diganti menjadi [text], beserta teks barunya; null bila tidak ada
     * yang berubah. Bagian lain dibiarkan sebagai transkrip otomatis, jadi masih ikut diperbarui oleh Rapikan.
     */
    fun change(text: String): Pair<List<Segment>, String>? {
        val old = merged.text
        val new = text.trim()
        if (new.isEmpty() || new == old) return null
        if (parts.size == 1) return parts to new
        val prefix = old.commonPrefixWith(new).length
        val suffix = old.drop(prefix).commonSuffixWith(new.drop(prefix)).length
        val oldEnd = old.length - suffix
        fun end(i: Int) = offsets[i] + texts[i].length
        var first = offsets.indexOfLast { it <= prefix }.coerceAtLeast(0)
        var last = first
        while (end(last) < oldEnd) last++
        fun replacement() = new.substring(offsets[first], new.length - (old.length - end(last))).trim()
        // Satu bagian dihapus seluruhnya: gabungkan dengan tetangganya supaya tidak tersisa segmen kosong.
        if (replacement().isEmpty()) if (first > 0) first-- else last++
        return parts.subList(first, last + 1) to replacement()
    }
}

/**
 * Jeda bicara bukan pergantian pembicara. Mesin transkripsi memotong segmen di tiap jeda dan akhir kalimat; di sini
 * segmen berurutan disambung lagi selama sidik suaranya (label pembicara) sama. Data di basis data tidak diubah, jadi
 * transkrip lama ikut rapi dan waktu tiap kalimat tetap ada untuk pemutar.
 *
 * Sebelum pembicara dikenali, teks tetap mengalir: hanya hening yang cukup panjang yang membuat paragraf baru.
 * Segmen aslinya tidak ikut digabung, supaya Kenali pembicara masih bisa memisahkan dua suara di satu paragraf.
 */
object TranscriptParagraphs {
    /** Sesudah selama ini paragraf ditutup di akhir kalimat berikutnya, supaya cap waktu tetap rapat. */
    const val SOFT_MS = 60_000L

    /** Batas keras untuk teks tanpa tanda baca. */
    const val HARD_MS = 90_000L

    /** Tanpa label pembicara: hening terpanjang sesudah kalimat selesai yang belum membuat paragraf baru. */
    const val UNLABELED_GAP_MS = 3_000L

    /** Sama, tetapi di tengah kalimat yang belum selesai (orang berpikir sebentar). */
    const val UNLABELED_MID_GAP_MS = 5_000L

    private val SENTENCE_END = Regex("[.?!…][\"”»’')\\]]*$")
    private val TRAILING_OFF = Regex("(…|\\.\\.\\.)[\"”»’')\\]]*$")

    fun group(segments: List<Segment>): List<TranscriptParagraph> {
        val out = ArrayList<TranscriptParagraph>()
        var cur = ArrayList<Segment>()
        for (s in segments) {
            if (s.text.isBlank()) continue
            if (cur.isNotEmpty() && !joins(cur, s)) {
                out += TranscriptParagraph(cur)
                cur = ArrayList()
            }
            cur += s
        }
        if (cur.isNotEmpty()) out += TranscriptParagraph(cur)
        return out
    }

    fun merge(segments: List<Segment>): List<Segment> = group(segments).map { it.merged }

    private fun joins(cur: List<Segment>, next: Segment): Boolean {
        val last = cur.last()
        if (last.speaker != next.speaker) return false
        val text = last.text.trim()
        val ended = SENTENCE_END.containsMatchIn(text)
        val length = next.endMs - cur.first().startMs
        if (length > HARD_MS || ended && length > SOFT_MS) return false
        if (next.speaker != null) return true
        val finished = ended && !TRAILING_OFF.containsMatchIn(text)
        return next.startMs - last.endMs <= if (finished) UNLABELED_GAP_MS else UNLABELED_MID_GAP_MS
    }
}
