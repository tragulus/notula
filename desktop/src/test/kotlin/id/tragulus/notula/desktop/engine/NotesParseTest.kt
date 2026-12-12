package id.tragulus.notula.desktop.engine

import id.tragulus.notula.core.MeetingNotes
import id.tragulus.notula.core.NotesFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Notula Mac 0.2.15: pembaca jawaban model catatan rapat, pemotong transkrip, dan pembuang butir kembar. */
class NotesParseTest {
    @Test
    fun parsesLineFormat() {
        val raw = """
            RINGKASAN: Rapat membahas jadwal monev.
            Dilanjutkan dengan anggaran.
            KEPUTUSAN: [12:30] Monev diundur ke Kamis.
            - KEPUTUSAN: [1:02:05] Anggaran disetujui
            TINDAK: [14:05] Kirim TOR ke panitia | Pembicara 2 | Jumat
            TINDAK LANJUT: [20:00] Cek ruang rapat | - | -
            Keputusan ini penting tetapi bukan baris berformat.
        """.trimIndent()
        val p = Notes.parse(raw)
        assertEquals("Rapat membahas jadwal monev. Dilanjutkan dengan anggaran.", p.summary)
        assertEquals(2, p.decisions.size)
        assertEquals(12, p.decisions[0].minute)
        assertEquals("Monev diundur ke Kamis", p.decisions[0].text)
        assertEquals(62, p.decisions[1].minute)
        assertEquals(2, p.actions.size)
        assertEquals("Kirim TOR ke panitia", p.actions[0].text)
        assertEquals("Pembicara 2", p.actions[0].owner)
        assertEquals("Jumat", p.actions[0].due)
        assertEquals("", p.actions[1].owner)
        assertEquals("", p.actions[1].due)
    }

    @Test
    fun ignoresThinkingAndBold() {
        val p = Notes.parse("<think>coba dulu</think>\n**RINGKASAN:** Singkat saja.")
        assertEquals("Singkat saja.", p.summary)
    }

    @Test
    fun dedupesNearDuplicates() {
        val items = listOf(
            Notes.Item(3, "Kirim laporan ke panitia monev"),
            Notes.Item(9, "Kirim laporan ke panitia monev."),
            Notes.Item(10, "Pesan ruang rapat lantai dua"),
        )
        assertEquals(2, Notes.dedupe(items).size)
    }

    @Test
    fun chunksByLength() {
        val lines = List(10) { "x".repeat(99) }
        val c = Notes.chunk(lines, 300)
        assertEquals(4, c.size)
        assertTrue(c.all { it.sumOf { l -> l.length + 1 } <= 300 })
    }

    @Test
    fun legacyLinesBecomeDraft() {
        val d = Notes.draftOf("RINGKASAN: Ringkas.\nKEPUTUSAN: [05:00] Setuju\nTINDAK: [07:00] Kirim TOR | Budi | Jumat")
        assertEquals("Ringkas.", d.brief)
        val n = NotesFormat.toNotes(d, MeetingNotes())
        assertEquals("Setuju [05:00]", n.decisions[0])
        assertEquals("Kirim TOR [07:00]", n.actionItems[0].text)
        assertEquals("Budi", n.actionItems[0].owner)
        assertEquals("Jumat", n.actionItems[0].dueText)
    }

    @Test
    fun jsonAnswerBecomesDraft() {
        val d = Notes.draftOf("{\"ringkasan\": \"Inti.\", \"topik\": [{\"judul\": \"Anggaran\", \"poin\": [{\"teks\": \"Dana PRIS\", \"waktu\": \"01:00\"}]}], \"keputusan\": [], \"tindak_lanjut\": []}")
        assertEquals("Anggaran", d.topics.single().title)
        assertEquals(60_000L, d.topics.single().points.single().atMs)
    }

    @Test
    fun mergedSummaryCleaned() {
        assertEquals("Rapat membahas badak.", Notes.cleanMerged("<think>x</think>\n**RINGKASAN:** Rapat membahas badak."))
    }
}
