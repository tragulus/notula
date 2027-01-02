package id.tragulus.kerani.asr

/**
 * Saat mulai tiap kata di satu segmen, dalam ms sejak awal segmen ("0,320,560"). Dipakai untuk memotong kalimat tepat
 * di pergantian pembicara. Satu angka per kata yang dipisah spasi.
 */
object WordTimes {
    private val WORD = Regex("\\S+")

    fun words(text: String): List<IntRange> = WORD.findAll(text).map { it.range }.toList()

    fun encode(startsMs: List<Long>, baseMs: Long): String =
        startsMs.joinToString(",") { (it - baseMs).coerceAtLeast(0L).toString() }

    /**
     * Saat mulai tiap kata [text], atau null bila tidak diketahui. Kamus istilah bisa menambah atau mengurangi satu dua
     * kata; selisih sekecil itu diratakan, selebihnya berarti teksnya sudah lain.
     */
    fun of(text: String, encoded: String): List<Long>? {
        if (encoded.isEmpty()) return null
        val t = encoded.split(',').map { it.toLongOrNull() ?: return null }
        val n = words(text).size
        return when {
            n == t.size -> t
            n == 0 || kotlin.math.abs(n - t.size) > maxOf(2, t.size / 10) -> null
            else -> List(n) { t[it * t.size / n] }
        }
    }
}
