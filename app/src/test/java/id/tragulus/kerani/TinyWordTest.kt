package id.tragulus.kerani

import id.tragulus.kerani.asr.AsrEvent
import id.tragulus.kerani.asr.TinyWord
import id.tragulus.kerani.refine.TinySentenceMerger
import org.junit.Assert.assertEquals
import org.junit.Test

class TinyWordTest {
    private fun words(vararg w: String) = w.mapIndexed { i, t -> TinyWord(t, i * 500L, i * 500L + 400) }

    @Test
    fun tanyaJawabDipecahPerKalimat() {
        assertEquals(
            listOf(AsrEvent.Final("Pariwisata, Mas?", 0, 900), AsrEvent.Final("Kemungkinan besar ya.", 1_000, 2_400), AsrEvent.Final("Karena", 2_500, 2_900)),
            TinyWord.sentences(words("Pariwisata,", "Mas?", "Kemungkinan", "besar", "ya.", "Karena")).map { it.copy(wordTimes = "") },
        )
    }

    @Test
    fun angkaDesimalTidakMemecah() {
        assertEquals(1, TinyWord.sentences(words("naik", "3.28", "persen.")).size)
        assertEquals(emptyList<AsrEvent.Final>(), TinyWord.sentences(emptyList()))
    }

    @Test
    fun penutupVideoKaranganDibuangSaatKalimatUtuh() {
        assertEquals(
            listOf(AsrEvent.Final("Tetaplah bersama kami.", 0, 1_400)),
            TinyWord.sentences(words("Tetaplah", "bersama", "kami.", "Terima", "kasih", "telah", "menonton!")).map { it.copy(wordTimes = "") },
        )
        val m = TinySentenceMerger()
        val out = listOf("Terima", "kasih", "telah", "menonton!", "Anda", "kembali.").flatMapIndexed { i, w -> m.add(w, i * 500L, i * 500L + 400) }
        assertEquals(listOf("Anda kembali."), out.map { it.text })
    }

    @Test
    fun ucapanTerimaKasihDiRapatTetapAda() {
        for (t in listOf("Terima kasih.", "Terima kasih sudah mendengarkan.")) {
            assertEquals(1, TinyWord.sentences(words(*t.split(" ").toTypedArray())).size)
        }
    }
}
