package id.tragulus.notula.desktop.engine

import id.tragulus.notula.core.NotulaDocument

/**
 * Notula 0.3.1: bahasa catatan rapat otomatis. Bahasa yang paling banyak dipakai di transkrip rapat itu dikenali dari
 * kata-kata umum bahasa Indonesia dan Inggris (transkrip campuran tetap bisa; yang dominan menang, seri = Indonesia).
 */
object NotesLanguage {
    private val idWords = setOf(
        "yang", "dan", "di", "ini", "itu", "dengan", "untuk", "tidak", "ada", "kita", "saya", "akan", "dari", "ke",
        "juga", "bisa", "sudah", "kalau", "jadi", "karena", "pada", "atau", "apa", "ya", "nya", "kami", "mereka",
        "harus", "belum", "lagi", "sama", "seperti", "dalam", "oleh", "bahwa", "tapi", "kemudian", "nanti", "bapak", "ibu",
        "kan", "gitu", "begitu", "sekarang", "masih", "saja", "aja", "lebih", "tersebut",
    )
    private val enWords = setOf(
        "the", "and", "is", "to", "of", "that", "it", "we", "you", "in", "for", "this", "be", "are", "have", "with",
        "not", "on", "so", "what", "can", "will", "do", "they", "was", "but", "there", "if", "would", "about", "our",
        "think", "just", "like", "which", "because", "should", "also", "then", "from", "at", "an", "has", "been",
    )
    private val word = Regex("[\\p{L}']+")

    /** "id" atau "en" menurut kata yang paling banyak muncul di [text]. */
    fun detectText(text: String): String {
        var id = 0
        var en = 0
        for (m in word.findAll(text.lowercase())) {
            val w = m.value
            if (w in idWords) id++ else if (w in enWords) en++
        }
        return if (en >= 5 && en > id) "en" else "id"
    }

    fun detect(doc: NotulaDocument): String =
        detectText(doc.segments.joinToString(" ") { it.text })

    /** Bahasa yang dipakai untuk catatan [doc]: pilihan manual di Pengaturan, atau hasil deteksi bila Otomatis. */
    fun resolve(doc: NotulaDocument): String = when (Settings.notesLanguage) {
        "en" -> "en"
        "id" -> "id"
        else -> detect(doc)
    }
}
