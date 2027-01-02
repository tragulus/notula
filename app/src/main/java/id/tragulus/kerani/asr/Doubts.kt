package id.tragulus.kerani.asr

/**
 * Kata yang mesin kurang yakin. Disimpan sebagai daftar "ke-berapa:kata", bukan posisi huruf, jadi tandanya hilang
 * sendiri begitu katanya dibetulkan oleh pengguna atau kamus.
 *
 * Diukur pada 300 rekaman FLEURS Indonesia (2 Jan 2027): di audio jauh 11% kata bertanda, 67% di antaranya
 * memang salah dan separuh kesalahan terjaring; di audio jernih 3% bertanda, 49% di antaranya salah.
 */
object Doubts {
    const val LIMIT = 0.5f
    const val AI_NOTE = "Kata bertanda (?) kurang jelas terdengar oleh mesin. Jangan dianggap pasti benar; cocokkan dengan konteksnya."
    private val WORD = Regex("\\S+")

    class Mark(val start: Int, val end: Int)

    /** Kata tanpa tanda baca di tepinya. */
    private fun cores(text: String): List<Mark> = WORD.findAll(text).mapNotNull { m ->
        val a = m.value.indexOfFirst { it.isLetterOrDigit() }
        if (a < 0) null else Mark(m.range.first + a, m.range.first + m.value.indexOfLast { it.isLetterOrDigit() } + 1)
    }.toList()

    /** [words]: kata berurutan dalam satu kalimat dengan keyakinannya (0..1). */
    fun of(words: List<Pair<String, Float>>): String {
        val seen = HashMap<String, Int>()
        val out = ArrayList<String>()
        for ((text, sure) in words) for (c in cores(text)) {
            val w = text.substring(c.start, c.end)
            val k = seen.merge(w, 1, Int::plus)!! - 1
            if (sure < LIMIT) out += "$k:$w"
        }
        return out.joinToString("\n")
    }

    /** Letak kata meragukan di [text]; kata yang bersebelahan jadi satu tanda. */
    fun marks(text: String, doubts: String): List<Mark> {
        val out = ArrayList<Mark>()
        for (c in matches(text, doubts)) {
            val last = out.lastOrNull()
            if (last != null && text.substring(last.end, c.start).isBlank()) out[out.size - 1] = Mark(last.start, c.end) else out += c
        }
        return out
    }

    private fun matches(text: String, doubts: String): List<Mark> {
        if (doubts.isEmpty()) return emptyList()
        val want = doubts.split('\n').toSet()
        val seen = HashMap<String, Int>()
        return cores(text).filter { c ->
            val w = text.substring(c.start, c.end)
            "${seen.merge(w, 1, Int::plus)!! - 1}:$w" in want
        }
    }

    /** Daftar tanpa kata di [start, end): pengguna bilang sudah benar. */
    fun confirm(text: String, doubts: String, start: Int, end: Int): String {
        val seen = HashMap<String, Int>()
        val done = cores(text).mapNotNull { c ->
            val w = text.substring(c.start, c.end)
            val key = "${seen.merge(w, 1, Int::plus)!! - 1}:$w"
            key.takeIf { c.start >= start && c.end <= end }
        }.toSet()
        return doubts.split('\n').filter { it !in done }.joinToString("\n")
    }

    /** Teks untuk AI: "Nida Tokar(?)". */
    fun annotate(text: String, doubts: String): String =
        StringBuilder(text).apply { marks(text, doubts).asReversed().forEach { insert(it.end, "(?)") } }.toString()
}
