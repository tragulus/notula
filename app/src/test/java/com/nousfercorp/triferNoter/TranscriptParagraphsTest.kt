package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.data.db.Segment
import com.nousfercorp.triferNoter.export.TranscriptParagraphs
import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptParagraphsTest {
    private fun seg(startSec: Int, endSec: Int, text: String, speaker: Int? = 0) =
        Segment(id = startSec + 1L, recordingId = 1, startMs = startSec * 1000L, endMs = endSec * 1000L, text = text, speaker = speaker)

    private fun texts(vararg s: Segment) = TranscriptParagraphs.merge(s.toList()).map { it.text }

    /** Keluhan uji HP 2 Jan 2027: satu pembicara, jeda sedikit, langsung jadi baris baru. */
    @Test
    fun `jeda satu pembicara tidak memotong baris`() {
        val merged = TranscriptParagraphs.merge(
            listOf(
                seg(0, 5, "So yeah, do you want to talk about"),
                seg(12, 13, "inbreeding?"),
                seg(15, 20, "Yes, I have presented this."),
                seg(21, 22, "Yeah.", speaker = 1),
                seg(23, 25, "Thank you."),
            ),
        )
        assertEquals(
            listOf("So yeah, do you want to talk about inbreeding? Yes, I have presented this.", "Yeah.", "Thank you."),
            merged.map { it.text },
        )
        assertEquals(0L to 20_000L, merged[0].startMs to merged[0].endMs)
    }

    /** Sebelum Kenali pembicara: teks mengalir, hanya hening panjang yang memisah. */
    @Test
    fun `tanpa label hanya hening panjang yang memotong`() {
        assertEquals(
            listOf("Ini cukup kuat. Jadi waktu kita… menghitung ulang. Hasilnya lima.", "Baik, lanjut", "besok"),
            texts(
                seg(0, 3, "Ini cukup kuat.", null), seg(5, 7, "Jadi waktu kita…", null),
                seg(12, 14, "menghitung ulang.", null), seg(17, 19, "Hasilnya lima.", null),
                seg(23, 25, "Baik, lanjut", null), seg(31, 32, "besok", null),
            ),
        )
    }

    @Test
    fun `monolog panjang tetap punya cap waktu berkala`() {
        val sentences = (0 until 30).map { seg(it * 10, it * 10 + 9, "Kalimat $it.") }
        TranscriptParagraphs.group(sentences).let { g ->
            assertEquals(5, g.size)
            assertEquals(30, g.sumOf { it.parts.size })
        }
        // Tanpa tanda baca: batas keras.
        val raw = TranscriptParagraphs.merge((0 until 30).map { seg(it * 10, it * 10 + 9, "kata $it") })
        assertEquals(true, raw.all { it.endMs - it.startMs <= TranscriptParagraphs.HARD_MS })
    }

    @Test
    fun `suntingan hanya menyentuh kalimat yang berubah`() {
        val p = TranscriptParagraphs.group(listOf(seg(0, 2, "Satu."), seg(3, 5, "Dua dua."), seg(6, 7, "Tiga."))).single()
        fun change(t: String) = p.change(t)?.let { (parts, text) -> parts.map { it.startMs / 1000 } to text }
        assertEquals(null, change("Satu. Dua dua. Tiga."))
        assertEquals(listOf(3L) to "Dua tiga.", change("Satu. Dua tiga. Tiga."))
        assertEquals(listOf(6L) to "Tiga. Empat.", change("Satu. Dua dua. Tiga. Empat."))
        // Bagian yang dihapus tidak boleh meninggalkan segmen kosong, dan hasil akhirnya harus persis teks pengguna.
        val edits = listOf(
            "Dua dua. Tiga.", "Satu. Tiga.", "Satu. Dua dua.", "Tiga.", "X", "Satu.Dua dua. Tiga.",
            "Nol. Satu. Dua dua. Tiga.", "Satu. Dua", "Satu, dua dua, tiga.", "Satu. Dua dua dua. Tiga.",
        )
        for (t in edits) {
            val (parts, text) = p.change(t)!!
            assertEquals(t, true, text.isNotBlank())
            val rest = p.parts.filter { it !in parts } + parts[0].copy(text = text)
            assertEquals(t, rest.sortedBy { it.startMs }.joinToString(" ") { it.text })
        }
    }

    @Test
    fun `ketukan menunjuk kalimat yang tepat`() {
        val p = TranscriptParagraphs.group(listOf(seg(0, 2, " Halo. "), seg(3, 5, "Apa kabar?"), seg(6, 7, "Baik."))).single()
        assertEquals("Halo. Apa kabar? Baik.", p.merged.text)
        assertEquals(listOf(0L, 3_000L, 6_000L), listOf(0, p.merged.text.indexOf("kabar"), p.merged.text.length).map { p.partAt(it).startMs })
    }
}
