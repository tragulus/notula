package id.tragulus.notula.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesFormatTest {
    @Test fun menitAsalDibaca() {
        val p = NotesFormat.splitCite("Kubangan aktif ditambah [12:34]")
        assertEquals("Kubangan aktif ditambah", p.text)
        assertEquals(754_000L, p.atMs)
        assertEquals(3_723_000L, NotesFormat.splitCite("x [1:02:03]").atMs)
        assertEquals(180_000L, NotesFormat.splitCite("bentuk lama [menit 3]").atMs)
        assertNull(NotesFormat.splitCite("tanpa menit").atMs)
        assertEquals(" [12:34]", NotesFormat.cite(754_000))
        assertEquals(" [1:02:03]", NotesFormat.cite(3_723_000))
    }

    private val jawaban = """
        <think>pikir dulu</think>
        Berikut catatannya: {"ringkasan": "Rapat membahas survei badak.", "topik": [
          {"judul": "Survei lapangan", "poin": [{"teks": "Kamera jebak ditambah 10 unit", "waktu": "03:10"},
                                                {"teks": "Jalur patroli \"baru\" diuji", "waktu": ""}]}],
         "keputusan": [{"teks": "Survei dimulai Januari", "waktu": "05:00"}],
         "tindak_lanjut": [{"tugas": "Susun RAB", "siapa": "Pak Agil", "tenggat": "Jumat", "waktu": "07:45"},
                           {"tugas": "Hubungi ALeRT", "siapa": "tidak disebut", "tenggat": "-", "waktu": ""}]}
        {"ringkasan": "Dibahas juga anggaran.", "topik": [{"judul": "survei lapangan", "poin": [{"teks": "Kamera jebak ditambah 10 unit.", "waktu": "09:00"}]},
          {"judul": "Anggaran", "poin": ["Dana dari PRIS [10:00]"]}], "keputusan": [], "tindak_lanjut": []}
    """.trimIndent()

    @Test fun jawabanModelDisusun() {
        val d = NotesFormat.parseModel(jawaban)!!
        assertEquals("Rapat membahas survei badak. Dibahas juga anggaran.", d.brief)
        assertEquals(listOf("Survei lapangan", "Anggaran"), d.topics.map { it.title })
        assertEquals(2, d.topics[0].points.size) // poin kembar dari bagian kedua dibuang
        assertEquals(190_000L, d.topics[0].points[0].atMs)
        assertEquals("Jalur patroli \"baru\" diuji", d.topics[0].points[1].text)
        assertEquals(600_000L, d.topics[1].points[0].atMs)
        assertEquals(listOf("Survei dimulai Januari"), d.decisions.map { it.text })
        assertEquals("Pak Agil", d.actions[0].owner)
        assertEquals("Jumat", d.actions[0].due)
        assertEquals("", d.actions[1].owner)
        assertEquals("", d.actions[1].due)
    }

    @Test fun bukanJsonMenghasilkanNull() {
        assertNull(NotesFormat.parseModel("RINGKASAN: rapat singkat"))
        assertNull(NotesFormat.parseModel("{\"lain\": 1}"))
    }

    @Test fun simpanLaluBacaSama() {
        val d = NotesFormat.parseModel(jawaban)!!
        val n = NotesFormat.toNotes(d, MeetingNotes(fieldNotes = listOf(FieldNote(1, "catatan"))))
        assertTrue(n.summary.startsWith("Rapat membahas survei badak."))
        assertTrue(n.summary.contains("### Survei lapangan\n- Kamera jebak ditambah 10 unit [03:10]"))
        assertEquals("Survei dimulai Januari [05:00]", n.decisions[0])
        assertEquals("Susun RAB [07:45]", n.actionItems[0].text)
        assertEquals("Jumat", n.actionItems[0].dueText)
        assertEquals(1, n.fieldNotes.size)
        val back = NotesFormat.draftOf(n)
        assertEquals(d.brief, back.brief)
        assertEquals(d.topics, back.topics)
        assertEquals(d.decisions, back.decisions)
        assertEquals(d.actions, back.actions)
    }

    @Test fun catatanLamaTetapTerbaca() {
        val n = MeetingNotes(
            summary = "Ringkasan lama tanpa topik.",
            decisions = listOf("Setuju [menit 2]"),
            actionItems = listOf(ActionItem("Kirim surat (tenggat: Senin) [menit 4]", owner = "Bu Ika")),
        )
        val d = NotesFormat.draftOf(n)
        assertEquals("Ringkasan lama tanpa topik.", d.brief)
        assertTrue(d.topics.isEmpty())
        assertEquals(120_000L, d.decisions[0].atMs)
        assertEquals(NotesFormat.Action("Kirim surat", "Bu Ika", "Senin", 240_000), d.actions[0])
    }

    @Test fun jawabanTerpotongTetapTerbaca() {
        val raw = "{\"ringkasan\": \"Singkat.\", \"topik\": [{\"judul\": \"A\", \"poin\": [{\"teks\": \"satu\", \"waktu\": \"00:10\"}, {\"teks\": \"du"
        val d = NotesFormat.parseModel(raw)!!
        assertEquals("Singkat.", d.brief)
        assertEquals(listOf("satu"), d.topics.single().points.map { it.text })
    }

    @Test fun teksPolosUntukHp() {
        val md = NotesFormat.summaryMarkdown("Singkat.", listOf(NotesFormat.Topic("Anggaran", listOf(NotesFormat.Point("Dana PRIS", 60_000)))))
        assertEquals("Singkat.\n\nAnggaran\n• Dana PRIS [01:00]", NotesFormat.toPlain(md))
    }

    @Test fun bahasaCatatanTersimpan() {
        val d = NotesFormat.parseModel("""{"ringkasan": "We agreed on the budget.", "topik": [], "keputusan": [{"teks": "Send the budget Friday", "waktu": "00:05"}], "tindak_lanjut": [{"tugas": "Send budget", "siapa": "Agil", "tenggat": "not mentioned", "waktu": ""}]}""")!!
        val n = NotesFormat.toNotes(d, MeetingNotes(), "en")
        assertEquals("en", n.language)
        assertEquals("", n.actionItems.single().dueText)
        val keep = NotesFormat.toNotes(d, n)
        assertEquals("en", keep.language)
    }
}
