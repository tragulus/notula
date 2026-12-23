package id.tragulus.notula.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Notula 0.3.4: teks yang dikoreksi pengguna tidak hilang. */
class EditedSegmentsTest {
    private fun seg(from: Long, to: Long, text: String, edited: Boolean = false) =
        TranscriptSegment(from, to, text, source = "rapikan", edited = edited)

    @Test
    fun koreksiDipertahankanSaatTranskripDiganti() {
        val old = listOf(seg(0, 1000, "lama"), seg(1000, 2000, "BRIN", edited = true), seg(2000, 3000, "lama juga"))
        val fresh = listOf(seg(0, 1000, "baru"), seg(900, 1800, "brin salah"), seg(2000, 3000, "baru juga"))
        assertEquals(listOf("baru", "BRIN", "baru juga"), EditedSegments.merge(old, fresh).map { it.text })
        assertEquals(fresh, EditedSegments.merge(old.map { it.copy(edited = false) }, fresh))
    }

    @Test
    fun tandaDipasangLagiHanyaBilaTeksSama() {
        val old = listOf(seg(0, 1000, "BRIN", edited = true), seg(1000, 2000, "KLHK", edited = true))
        val back = EditedSegments.restoreFlags(old, listOf(seg(0, 1000, "BRIN"), seg(1000, 2000, "diganti")))
        assertTrue(back[0].edited); assertFalse(back[1].edited)
    }

    @Test
    fun tandaDitulisHanyaBilaBenar() {
        fun json(edited: Boolean) = NotulaFile.entries(NotulaDocument(RecordingMeta(title = "x", createdAtEpochMs = 1, durationMs = 1), listOf(seg(0, 1, "a", edited))))
            .first { it.first == "transcript.json" }.second.toString(Charsets.UTF_8)
        // Rekaman tanpa koreksi harus menghasilkan isi yang sama persis dengan versi sebelumnya (sidik sinkron tetap).
        assertEquals("""[{"startMs":0,"endMs":1,"text":"a","speakerId":null,"source":"rapikan"}]""", json(false).replace(Regex("\\s"), ""))
        assertTrue("edited" in json(true))
        val doc = NotulaDocument(RecordingMeta(title = "x", createdAtEpochMs = 1, durationMs = 1), listOf(seg(0, 1, "a", true), seg(1, 2, "b")))
        assertEquals(listOf(true, false), NotulaFile.fromBytes(NotulaFile.toBytes(doc)).segments.map { it.edited })
    }
}
