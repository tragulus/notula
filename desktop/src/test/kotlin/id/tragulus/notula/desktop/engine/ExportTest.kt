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
            summary = "Membahas RAB. [menit 0]",
            decisions = listOf("RAB dikirim Jumat. [menit 0]"),
            actionItems = listOf(ActionItem("Kirim RAB (tenggat: Jumat) [menit 0]", owner = "Pak Agil")),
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
        assertEquals(listOf("Pembahasan", "Keputusan", "Tindak Lanjut", "Lampiran: Transkrip"), headings)
        val table = blocks.filterIsInstance<Block.Table>().single()
        assertEquals(listOf("No", "Tugas", "Penanggung jawab", "Tenggat"), table.headers)
        assertEquals(listOf("1", "Kirim RAB [menit 0]", "Pak Agil", "Jumat"), table.rows.single())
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
        assertTrue(md.contains("| 1 | Kirim RAB [menit 0] | Pak Agil | Jumat |"))
        assertTrue(md.contains("[00:00:05] Pak Agil: Setuju, kirim Jumat 👍."))
    }

    @Test
    fun namaBerkasAman() {
        assertEquals("Rapat RAB BadakJawa.docx", Export.fileName(doc.meta.title, "docx"))
        assertEquals("Notula.pdf", Export.fileName("///", "pdf"))
    }

    @Test
    fun docxDanPdfTertulis() {
        val dir = createTempDirFor("ekspor")
        val blocks = Export.blocks(doc, includeTranscript = true, draft = true)
        val docx = File(dir, "a.docx")
        com.nousfercorp.triferNoter.export.DocxWriter.write(blocks, docx)
        ZipFile(docx).use { z -> assertTrue(z.getEntry("word/document.xml") != null) }
        val pdf = File(dir, "a.pdf")
        PdfExport.write(blocks, pdf, footer = "Notula")
        assertTrue(pdf.readBytes().copyOfRange(0, 5).toString(Charsets.US_ASCII) == "%PDF-")
        dir.deleteRecursively()
    }

    private fun createTempDirFor(name: String): File =
        File(System.getProperty("java.io.tmpdir"), "notula-test-$name-${System.nanoTime()}").apply { mkdirs() }
}
