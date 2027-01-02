package id.tragulus.kerani

import id.tragulus.kerani.ai.AiExportBuilder
import id.tragulus.kerani.ai.AiExportOptions
import id.tragulus.kerani.ai.AiTemplate
import id.tragulus.kerani.asr.Doubts
import id.tragulus.kerani.asr.TinyWord
import id.tragulus.kerani.data.db.Segment
import id.tragulus.kerani.export.TranscriptParagraph
import id.tragulus.kerani.refine.TinySentenceMerger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubtsTest {
    private val words = listOf("tadi" to .9f, "Nida" to .3f, "Tokar" to .2f, "petani," to .8f, "petani." to .1f)
    private val text = words.joinToString(" ") { it.first }
    private val doubts = Doubts.of(words)
    private fun marked(t: String, d: String = doubts) = Doubts.marks(t, d).map { t.substring(it.start, it.end) }

    @Test
    fun kataBersebelahanJadiSatuTandaDanKataSamaTidakTertukar() {
        assertEquals(listOf("Nida Tokar", "petani"), marked(text))
        assertEquals("tadi Nida Tokar(?) petani, petani(?).", Doubts.annotate(text, doubts))
    }

    @Test
    fun tandaHilangBilaDibetulkanAtauDisetujui() {
        assertEquals(listOf("petani"), marked(text.replace("Nida Tokar", "Nilai Tukar")))
        val m = Doubts.marks(text, doubts)[0]
        assertEquals(listOf("petani"), marked(text, Doubts.confirm(text, doubts, m.start, m.end)))
        assertTrue(Doubts.marks("apa saja", "").isEmpty())
    }

    @Test
    fun keduaJalurMesinMembawaTandanya() {
        val live = TinyWord.sentences(words.mapIndexed { i, (w, p) -> TinyWord(w, i * 100L, i * 100L + 90, p) })
        assertEquals(listOf("Nida Tokar", "petani"), live.flatMap { marked(it.text, it.doubts) })
        val merger = TinySentenceMerger()
        val file = words.flatMapIndexed { i, (w, p) -> merger.add(w, i * 100L, i * 100L + 90, p) }
        assertEquals(listOf("Nida Tokar", "petani"), file.flatMap { marked(it.text, it.doubts) })
        // Kalimat berikutnya mulai bersih.
        assertEquals("", merger.add("Selesai.", 900, 990).single().doubts)
    }

    @Test
    fun letakDiParagrafGabungan() {
        val a = Segment(id = 1, recordingId = 1, startMs = 0, endMs = 900, text = "Baik, mulai.")
        val b = Segment(id = 2, recordingId = 1, startMs = 1000, endMs = 2000, text = text, doubts = doubts)
        val p = TranscriptParagraph(listOf(a, b))
        assertEquals(listOf("Nida Tokar", "petani"), p.doubts.map { p.merged.text.substring(it.start, it.end) })
        assertEquals(listOf("petani"), marked(text, p.confirm(p.doubts[0])))
    }

    @Test
    fun ditandaiUntukAiTetapiTeksPolosBersih() {
        val s = listOf(Segment(id = 1, recordingId = 1, startMs = 0, endMs = 900, text = text, doubts = doubts))
        fun build(t: AiTemplate) = AiExportBuilder.build("Rapat", 0, 900, s, AiExportOptions(t))[0].text
        assertTrue(build(AiTemplate.MEETING).let { "Nida Tokar(?)" in it && Doubts.AI_NOTE in it })
        assertFalse("(?)" in build(AiTemplate.NONE))
    }
}
