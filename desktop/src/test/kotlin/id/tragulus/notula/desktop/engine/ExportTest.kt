package id.tragulus.notula.desktop.engine

import com.nousfercorp.triferNoter.export.Block
import id.tragulus.notula.core.ActionItem
import id.tragulus.notula.core.MeetingNotes
import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.RecordingMeta
import id.tragulus.notula.core.Speaker
import id.tragulus.notula.core.TranscriptSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class ExportTest {
    private val doc = NotulaDocument(
        meta = RecordingMeta(title = "Rapat RAB: Badak/Jawa", createdAtEpochMs = 1_765_500_000_000, durationMs = 3_900_000),
        segments = listOf(
            TranscriptSegment(0, 5000, "Kita mulai.", speakerId = 1),
            TranscriptSegment(5000, 9000, "Setuju, kirim Jumat 👍.", speakerId = 0),
        ),
        speakers = listOf(Speaker(0, "Pak Agil"), Speaker(1, "")),
        notes = MeetingNotes(
            summary = "Membahas RAB.\n\n### Anggaran\n- Biaya kamera jebak dihitung ulang [00:05]",
            decisions = listOf("RAB dikirim Jumat. [00:05]"),
            actionItems = listOf(ActionItem("Kirim RAB [00:05]", owner = "Pak Agil", dueText = "Jumat")),
        ),
    )

    @Test
    fun tenggatDipisahDariTugas() {
        assertEquals("Kirim RAB [menit 0]" to "Jumat", Export.splitDue("Kirim RAB (tenggat: Jumat) [menit 0]"))
        assertEquals("Tanpa tenggat" to "", Export.splitDue("Tanpa tenggat"))
    }

    @Test
    fun susunanSamaDenganHp() {
        val blocks = Export.blocks(doc, includeTranscript = true, draft = true)
        val headings = blocks.filterIsInstance<Block.Heading>().map { it.text }
        assertEquals(listOf("Ringkasan", "Pembahasan", "1. Anggaran", "Keputusan", "Tindak Lanjut", "Lampiran: Transkrip"), headings)
        assertEquals(2, blocks.filterIsInstance<Block.Heading>().first { it.text == "1. Anggaran" }.level)
        assertTrue(blocks.filterIsInstance<Block.Paragraph>().any { it.text == "1.  RAB dikirim Jumat. [00:05]" })
        val table = blocks.filterIsInstance<Block.Table>().single()
        assertEquals(listOf("No", "Tugas", "Penanggung jawab", "Tenggat", "Menit"), table.headers)
        assertEquals(listOf("1", "Kirim RAB", "Pak Agil", "Jumat", "00:05"), table.rows.single())
        // Pembicara tanpa nama memakai "Pembicara N" seperti di HP; peserta urut pertama bicara.
        assertEquals("Pembicara 2, Pak Agil", blocks.filterIsInstance<Block.Field>().first { it.label == "Peserta" }.value)
        assertTrue(blocks.filterIsInstance<Block.Paragraph>().any { it.text == "[00:00:00] Pembicara 2: Kita mulai." })
        assertTrue(Export.blocks(doc, includeTranscript = false, draft = false).none { it is Block.Heading && it.text.startsWith("Lampiran") })
    }

    @Test
    fun paketAiMemuatPromptCatatanDanTranskrip() {
        val md = Export.markdown(doc, draft = false)
        assertTrue(md.startsWith("# Tugas untuk AI"))
        assertTrue(md.contains("- Judul: Rapat RAB: Badak/Jawa"))
        assertTrue(md.contains("| 1 | Kirim RAB | Pak Agil | Jumat | 00:05 |"))
        assertTrue(md.contains("### 1. Anggaran"))
        assertTrue(md.contains("[00:00:05] Pak Agil: Setuju, kirim Jumat 👍."))
    }

    @Test
    fun catatanMarkdownRapi() {
        val md = Export.notesMarkdown(doc, includeTranscript = false, draft = true)
        assertTrue(md.startsWith("# Rapat RAB: Badak/Jawa\n"))
        assertTrue(md.contains("**Peserta:** Pembicara 2, Pak Agil"))
        assertTrue(md.contains("## Ringkasan\n\nMembahas RAB."))
        assertTrue(md.contains("### 1. Anggaran\n\n- Biaya kamera jebak dihitung ulang [00:05]"))
        assertTrue(md.contains("## Keputusan\n\n1. RAB dikirim Jumat. [00:05]"))
        assertTrue(md.contains("| 1 | Kirim RAB | Pak Agil | Jumat | 00:05 |"))
        assertTrue(!md.contains("Lampiran"))
        assertTrue(Export.notesMarkdown(doc, includeTranscript = true, draft = false).contains("- [00:00:05] **Pak Agil:** Setuju"))
    }

    @Test
    fun catatanLamaTetapRapi() {
        val old = doc.copy(notes = MeetingNotes(actionItems = listOf(ActionItem("Kirim RAB (tenggat: Jumat) [menit 2]", owner = "Pak Agil"))))
        val table = Export.blocks(old, includeTranscript = false, draft = false).filterIsInstance<Block.Table>().single()
        assertEquals(listOf("1", "Kirim RAB", "Pak Agil", "Jumat", "02:00"), table.rows.single())
    }

    @Test
    fun namaBerkasAman() {
        assertEquals("Rapat RAB BadakJawa.docx", Export.fileName(doc.meta.title, "docx"))
        assertEquals("Kerani.pdf", Export.fileName("///", "pdf"))
    }

    @Test
    fun docxDanPdfTertulis() {
        val dir = createTempDirFor("ekspor")
        val blocks = Export.blocks(doc, includeTranscript = true, draft = true)
        val docx = File(dir, "a.docx")
        com.nousfercorp.triferNoter.export.DocxWriter.write(blocks, docx)
        ZipFile(docx).use { z -> assertTrue(z.getEntry("word/document.xml") != null) }
        val pdf = File(dir, "a.pdf")
        PdfExport.write(blocks, pdf, footer = "Kerani")
        assertTrue(pdf.readBytes().copyOfRange(0, 5).toString(Charsets.US_ASCII) == "%PDF-")
        dir.deleteRecursively()
    }

    private fun createTempDirFor(name: String): File =
        File(System.getProperty("java.io.tmpdir"), "notula-test-$name-${System.nanoTime()}").apply { mkdirs() }

    @Test
    fun catatanInggrisBerjudulInggris() {
        val en = doc.copy(notes = doc.notes.copy(language = "en"))
        val md = Export.notesMarkdown(en, includeTranscript = false, draft = false)
        assertTrue(md.contains("**Participants:** Pembicara 2, Pak Agil"))
        assertTrue(md.contains("## Summary\n\nMembahas RAB."))
        assertTrue(md.contains("## Decisions\n\n1. RAB dikirim Jumat. [00:05]"))
        assertTrue(md.contains("| No | Task | Owner | Due | Minute |"))
        val headings = Export.blocks(en, includeTranscript = true, draft = false).filterIsInstance<Block.Heading>().map { it.text }
        assertEquals(listOf("Summary", "Discussion", "1. Anggaran", "Decisions", "Action Items", "Appendix: Transcript"), headings)
    }
}
