package id.tragulus.kerani

import id.tragulus.kerani.asr.AsrEvent
import id.tragulus.kerani.asr.TinyWord
import org.junit.Assert.assertEquals
import org.junit.Test

class TinyWordTest {
    private fun words(vararg w: String) = w.mapIndexed { i, t -> TinyWord(t, i * 500L, i * 500L + 400) }

    @Test
    fun tanyaJawabDipecahPerKalimat() {
        assertEquals(
            listOf(AsrEvent.Final("Pariwisata, Mas?", 0, 900), AsrEvent.Final("Kemungkinan besar ya.", 1_000, 2_400), AsrEvent.Final("Karena", 2_500, 2_900)),
            TinyWord.sentences(words("Pariwisata,", "Mas?", "Kemungkinan", "besar", "ya.", "Karena")),
        )
    }

    @Test
    fun angkaDesimalTidakMemecah() {
        assertEquals(1, TinyWord.sentences(words("naik", "3.28", "persen.")).size)
        assertEquals(emptyList<AsrEvent.Final>(), TinyWord.sentences(emptyList()))
    }
}
