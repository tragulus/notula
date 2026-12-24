package id.tragulus.notula.desktop.engine

import com.nousfercorp.triferNoter.ai.AiPrompts
import com.nousfercorp.triferNoter.ai.AiTemplate
import com.nousfercorp.triferNoter.export.Block
import com.nousfercorp.triferNoter.export.DocxWriter
import com.nousfercorp.triferNoter.util.formatClock
import com.nousfercorp.triferNoter.util.formatDurationShort
import id.tragulus.notula.core.NotesFormat
import id.tragulus.notula.core.NotulaDocument
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDFont
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Notula Mac 0.2.15: Ekspor seperti di HP. Isi dokumen (judul, info rapat, Pembahasan, Keputusan, tabel Tindak
 * Lanjut, lampiran transkrip) disusun sama dengan ExportDocument HP; DOCX memakai penulis DOCX HP apa adanya,
 * PDF memakai PDFBox (PDF HP memakai grafik Android yang tidak ada di Mac), Paket AI memakai prompt HP yang sama.
 *
 * 0.2.16: catatan disusun rapi dari [NotesFormat]: Ringkasan, Pembahasan per topik (subjudul dan butir), Keputusan
 * bernomor, tabel Tindak lanjut (No, Tugas, Penanggung jawab, Tenggat, Menit). Format baru: Catatan rapat (.md).
 */
object Export {
    enum class Format(private val labelId: String, private val labelEn: String, val ext: String, val transcriptOption: Boolean) {
        DOCX("Word (.docx)", "Word (.docx)", "docx", true),
        PDF("PDF", "PDF", "pdf", true),
        NOTES_MD("Catatan rapat (.md)", "Meeting notes (.md)", "md", true),
        AI_MD("Paket AI (.md)", "AI pack (.md)", "md", false),
        AI_ZIP("Paket AI (.zip)", "AI pack (.zip)", "zip", false),
        NOTULA("Berkas .notula (buka di HP)", ".notula file (open on the phone)", "notula", false);

        val label: String get() = id.tragulus.notula.desktop.tr(labelId, labelEn)
    }

    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, HH.mm", Locale.forLanguageTag("id-ID"))

    private val DATE_EN: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy, h:mm a", Locale.ENGLISH)

    /** Tanggal rapat; bahasa Inggris bila catatan rapatnya berbahasa Inggris (0.2.16). */
    fun dateText(doc: NotulaDocument): String =
        (if (doc.notes.language == "en") DATE_EN else DATE).format(Instant.ofEpochMilli(doc.meta.createdAtEpochMs).atZone(ZoneId.systemDefault()))

    fun durationText(doc: NotulaDocument): String = formatDurationShort(doc.meta.durationMs)

    /** Nama pembicara untuk [id]; sama dengan HP: "Pembicara N" bila belum dinamai. */
    fun speakerName(doc: NotulaDocument, id: Int?): String? =
        id?.let { s -> doc.speakers.firstOrNull { it.id == s }?.name?.takeIf { it.isNotBlank() } ?: "Pembicara ${s + 1}" }

    /** Peserta yang bicara, urut pertama kali bicara. */
    fun participants(doc: NotulaDocument): List<String> =
        doc.segments.filter { it.text.isNotBlank() }.sortedBy { it.startMs }.mapNotNull { it.speakerId }.distinct()
            .mapNotNull { speakerName(doc, it) }.distinct()

    private val dueRe = Regex("""\s*\(tenggat:\s*([^)]*)\)""", RegexOption.IGNORE_CASE)

    /** Tugas dan tenggat dari bentuk 0.2.15, "... (tenggat: Jumat)". */
    fun splitDue(text: String): Pair<String, String> {
        val m = dueRe.find(text) ?: return text.trim() to ""
        return text.removeRange(m.range).trim() to m.groupValues[1].trim()
    }

    private fun minute(atMs: Long?) = atMs?.let { NotesFormat.stamp(it) } ?: "-"

    fun blocks(doc: NotulaDocument, includeTranscript: Boolean, draft: Boolean): List<Block> {
        val n = doc.notes
        val en = n.language == "en"
        fun t(id: String, e: String) = if (en) e else id
        val d = NotesFormat.draftOf(n)
        val out = ArrayList<Block>()
        out += Block.Title(doc.meta.title.trim().ifBlank { "Kerani" })
        out += Block.Field(t("Tanggal", "Date"), dateText(doc))
        out += Block.Field(t("Durasi", "Duration"), durationText(doc))
        participants(doc).joinToString(", ").takeIf { it.isNotBlank() }?.let { out += Block.Field(t("Peserta", "Participants"), it) }
        if (draft) {
            out += Block.Paragraph(
                t("Catatan rapat ini draf yang dibuat AI di perangkat dari transkrip. Periksa sebelum dibagikan.", "These meeting notes are an AI draft made on the device from the transcript. Check them before sharing."),
                muted = true,
            )
        }

        if (d.brief.isNotBlank()) {
            out += Block.Heading(t("Ringkasan", "Summary"))
            d.brief.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { out += Block.Paragraph(it) }
        }
        out += Block.Heading(t("Pembahasan", "Discussion"))
        if (d.topics.isEmpty()) out += Block.Paragraph("-", muted = true)
        d.topics.forEachIndexed { i, t ->
            out += Block.Heading("${i + 1}. ${t.title}", level = 2)
            t.points.forEach { p -> out += Block.Paragraph("•  " + p.text + NotesFormat.cite(p.atMs)) }
        }
        out += Block.Heading(t("Keputusan", "Decisions"))
        if (d.decisions.isEmpty()) out += Block.Paragraph("-", muted = true)
        d.decisions.forEachIndexed { i, p -> out += Block.Paragraph("${i + 1}.  " + p.text + NotesFormat.cite(p.atMs)) }

        out += Block.Heading(t("Tindak Lanjut", "Action Items"))
        if (d.actions.isEmpty()) {
            out += Block.Paragraph("-", muted = true)
        } else {
            out += Block.Table(
                headers = listOf("No", t("Tugas", "Task"), t("Penanggung jawab", "Owner"), t("Tenggat", "Due"), t("Menit", "Minute")),
                rows = d.actions.mapIndexed { i, a -> listOf("${i + 1}", a.task, a.owner.ifBlank { "-" }, a.due.ifBlank { "-" }, minute(a.atMs)) },
                weights = listOf(0.07f, 0.47f, 0.2f, 0.15f, 0.11f),
            )
        }

        if (n.fieldNotes.any { it.text.isNotBlank() }) {
            out += Block.Heading(t("Catatan Lapangan", "Field Notes"))
            out += Block.Table(
                headers = listOf(t("Menit", "Minute"), t("Catatan", "Note")),
                rows = n.fieldNotes.filter { it.text.isNotBlank() }.map { listOf(formatClock(it.atMs), it.text.trim()) },
                weights = listOf(0.18f, 0.82f),
            )
        }

        val segs = doc.segments.filter { it.text.isNotBlank() }
        if (includeTranscript && segs.isNotEmpty()) {
            out += Block.Heading(t("Lampiran: Transkrip", "Appendix: Transcript"))
            out += Block.Paragraph(t("Transkrip dibuat otomatis dari rekaman suara dan mungkin memuat salah dengar.", "The transcript was made automatically from the recording and may contain mishearings."), muted = true)
            for (s in segs) {
                val who = speakerName(doc, s.speakerId)?.let { "$it: " }.orEmpty()
                out += Block.Paragraph("[${formatClock(s.startMs)}] $who${s.text.trim()}")
            }
        }
        return out
    }

    /** Isi catatan rapat dalam Markdown (dipakai Catatan rapat .md dan Paket AI). [h] awalan judul bagian. */
    private fun StringBuilder.notesMarkdown(d: NotesFormat.Draft, h: String, tag: String, en: Boolean = false) {
        fun t(id: String, e: String) = if (en) e else id
        if (d.brief.isNotBlank()) append("$h ${t("Ringkasan", "Summary")}$tag\n\n").append(d.brief.trim()).append("\n\n")
        if (d.topics.isNotEmpty()) {
            append("$h ${t("Pembahasan", "Discussion")}$tag\n\n")
            d.topics.forEachIndexed { i, t ->
                append("$h# ${i + 1}. ${t.title}\n\n")
                t.points.forEach { append("- ").append(it.text).append(NotesFormat.cite(it.atMs)).append('\n') }
                append('\n')
            }
        }
        if (d.decisions.isNotEmpty()) {
            append("$h ${t("Keputusan", "Decisions")}$tag\n\n")
            d.decisions.forEachIndexed { i, p -> append("${i + 1}. ").append(p.text).append(NotesFormat.cite(p.atMs)).append('\n') }
            append('\n')
        }
        if (d.actions.isNotEmpty()) {
            append("$h ${t("Tindak lanjut", "Action items")}$tag\n\n")
            append(t("| No | Tugas | Penanggung jawab | Tenggat | Menit |\n", "| No | Task | Owner | Due | Minute |\n")).append("|---|---|---|---|---|\n")
            d.actions.forEachIndexed { i, a ->
                append("| ${i + 1} | ${cell(a.task)} | ${cell(a.owner.ifBlank { "-" })} | ${cell(a.due.ifBlank { "-" })} | ${minute(a.atMs)} |\n")
            }
            append('\n')
        }
    }

    /** Catatan rapat sebagai dokumen Markdown yang rapi (0.2.16). */
    fun notesMarkdown(doc: NotulaDocument, includeTranscript: Boolean, draft: Boolean): String = buildString {
        val en = doc.notes.language == "en"
        fun t(id: String, e: String) = if (en) e else id
        append("# ").append(doc.meta.title.trim().ifBlank { "Kerani" }).append("\n\n")
        append(t("**Tanggal:** ", "**Date:** ")).append(dateText(doc)).append("  \n")
        append(t("**Durasi:** ", "**Duration:** ")).append(durationText(doc))
        participants(doc).joinToString(", ").takeIf { it.isNotBlank() }?.let { append(t("  \n**Peserta:** ", "  \n**Participants:** ")).append(it) }
        append("\n\n")
        if (draft) append(t("> Catatan ini draf yang dibuat AI di perangkat dari transkrip. Periksa sebelum dibagikan.\n\n", "> These notes are an AI draft made on the device from the transcript. Check them before sharing.\n\n"))
        val d = NotesFormat.draftOf(doc.notes)
        if (d.isEmpty) append(t("_Belum ada catatan rapat._\n\n", "_No meeting notes yet._\n\n")) else notesMarkdown(d, "##", "", en)
        val field = doc.notes.fieldNotes.filter { it.text.isNotBlank() }
        if (field.isNotEmpty()) {
            append(t("## Catatan lapangan\n\n", "## Field notes\n\n"))
            field.forEach { append("- [").append(formatClock(it.atMs)).append("] ").append(it.text.trim()).append('\n') }
            append('\n')
        }
        if (includeTranscript && doc.segments.any { it.text.isNotBlank() }) {
            append(t("## Lampiran: Transkrip\n\n", "## Appendix: Transcript\n\n"))
            append(t("_Transkrip dibuat otomatis dari rekaman suara dan mungkin memuat salah dengar._\n\n", "_The transcript was made automatically from the recording and may contain mishearings._\n\n"))
            for (s in doc.segments.filter { it.text.isNotBlank() }) {
                append("- [").append(formatClock(s.startMs)).append("] ")
                speakerName(doc, s.speakerId)?.let { append("**").append(it).append(":** ") }
                append(s.text.trim()).append('\n')
            }
        }
    }

    /** Paket AI satu berkas, format sama dengan HP: prompt, info rapat, catatan, lalu transkrip lengkap. */
    fun markdown(doc: NotulaDocument, draft: Boolean, template: AiTemplate = AiTemplate.MEETING): String = buildString {
        val title = doc.meta.title.trim()
        val prompt = AiPrompts.promptFor(template, "", title, dateText(doc), durationText(doc))
        if (prompt.isNotBlank()) {
            append("# Tugas untuk AI\n\n").append(prompt.trim()).append("\n\n")
            append("Gunakan info rapat, catatan lapangan, dan transkrip di bawah ini.\n\n")
        }
        append("# Info rapat\n\n")
        append("- Judul: ").append(title).append('\n')
        append("- Tanggal: ").append(dateText(doc)).append('\n')
        append("- Durasi: ").append(durationText(doc)).append('\n')
        participants(doc).joinToString(", ").takeIf { it.isNotBlank() }?.let { append("- Peserta: ").append(it).append('\n') }
        append('\n')

        val tag = if (draft) " (draf AI di ${Platform.device}, belum diperiksa)" else " (catatan pengguna)"
        notesMarkdown(NotesFormat.draftOf(doc.notes), "##", tag)
        val field = doc.notes.fieldNotes.filter { it.text.isNotBlank() }
        if (field.isNotEmpty()) {
            append("# Catatan lapangan\n\n")
            field.forEach { append("- [").append(formatClock(it.atMs)).append("] ").append(it.text.trim()).append('\n') }
            append('\n')
        }
        append("# Transkrip\n\n")
        append("Transkrip dibuat otomatis; nama orang dan istilah bisa salah dengar.\n\n")
        for (s in doc.segments.filter { it.text.isNotBlank() }) {
            append('[').append(formatClock(s.startMs)).append("] ")
            speakerName(doc, s.speakerId)?.let { append(it).append(": ") }
            append(s.text.trim()).append('\n')
        }
    }

    private fun cell(s: String) = s.replace('|', '/').replace('\n', ' ').trim()

    /** Nama berkas aman dari judul rekaman (sama dengan HP). */
    fun fileName(title: String, ext: String): String {
        val base = title.trim().replace(Regex("[^\\p{L}\\p{N} _-]+"), "").replace(Regex("\\s+"), " ").trim().take(60)
        return base.ifBlank { "Kerani" } + "." + ext
    }

    /** Tulis [rec] ke [out] dalam [format]. */
    fun write(rec: Recording, format: Format, includeTranscript: Boolean, out: File) {
        val doc = rec.doc
        val draft = Notes.isDraft(rec)
        val tmp = File(out.parentFile, ".${out.name}.tmp")
        try {
            when (format) {
                Format.DOCX -> DocxWriter.write(blocks(doc, includeTranscript, draft), tmp)
                Format.PDF -> PdfExport.write(blocks(doc, includeTranscript, draft), tmp, footer = "Kerani · ${doc.meta.title.trim()}")
                Format.NOTES_MD -> tmp.writeText(notesMarkdown(doc, includeTranscript, draft), Charsets.UTF_8)
                Format.AI_MD -> tmp.writeText(markdown(doc, draft), Charsets.UTF_8)
                Format.AI_ZIP -> ZipOutputStream(tmp.outputStream().buffered()).use { zip ->
                    zip.putNextEntry(ZipEntry("paket.md"))
                    zip.write(markdown(doc, draft).toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
                Format.NOTULA -> rec.export(tmp)
            }
            if (out.exists()) out.delete()
            if (!tmp.renameTo(out)) { tmp.copyTo(out, overwrite = true); tmp.delete() }
            Log.write("ekspor", "${format.name} ${out.length() / 1024} KB")
        } finally {
            tmp.delete()
        }
    }
}

/** PDF A4 dengan tata letak sama dengan PDF HP: teks dibungkus, tabel bergaris, nomor halaman di kaki. */
object PdfExport {
    private const val PAGE_W = 595f
    private const val PAGE_H = 842f
    private const val MARGIN = 50f
    private const val CONTENT_W = PAGE_W - 2 * MARGIN

    private val DARK = floatArrayOf(17 / 255f, 17 / 255f, 17 / 255f)
    private val MUTED = floatArrayOf(120 / 255f, 120 / 255f, 120 / 255f)
    private val LINE = floatArrayOf(187 / 255f, 187 / 255f, 187 / 255f)
    private val HEAD_FILL = floatArrayOf(242 / 255f, 242 / 255f, 242 / 255f)

    fun write(blocks: List<Block>, out: File, footer: String) {
        PDDocument().use { doc ->
            val ctx = Ctx(doc, Fonts.load(doc), footer)
            for (b in blocks) ctx.draw(b)
            ctx.finish()
            doc.save(out)
        }
    }

    private class Fonts(val regular: PDFont, val bold: PDFont) {
        private val ok = HashMap<Long, Boolean>()

        /** Ganti huruf yang tidak ada di fon dengan "?" agar PDF tetap jadi (mis. emoji). */
        fun safe(font: PDFont, text: String): String = buildString {
            val fid = if (font === bold) 1L shl 32 else 0L
            var i = 0
            val s = text.replace('\t', ' ').replace('\r', ' ')
            while (i < s.length) {
                val cp = s.codePointAt(i)
                val ch = String(Character.toChars(cp))
                val good = ok.getOrPut(fid or cp.toLong()) { runCatching { font.encode(ch); true }.getOrDefault(false) }
                append(if (good) ch else "?")
                i += Character.charCount(cp)
            }
        }

        fun width(font: PDFont, text: String, size: Float): Float = font.getStringWidth(safe(font, text)) / 1000f * size

        companion object {
            private val dirs = listOf("/System/Library/Fonts/Supplemental", "/Library/Fonts", "/System/Library/Fonts")

            private fun find(vararg names: String): File? =
                names.asSequence().flatMap { n -> dirs.asSequence().map { File(it, n) } }.firstOrNull { it.isFile }

            fun load(doc: PDDocument): Fonts {
                val reg = find("Arial.ttf", "Arial Unicode.ttf")?.let { f -> runCatching { PDType0Font.load(doc, f) }.getOrNull() }
                val bold = find("Arial Bold.ttf")?.let { f -> runCatching { PDType0Font.load(doc, f) }.getOrNull() }
                val r: PDFont = reg ?: PDType1Font(Standard14Fonts.FontName.HELVETICA)
                val b: PDFont = bold ?: if (reg != null) reg else PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD)
                return Fonts(r, b)
            }
        }
    }

    private class Ctx(val doc: PDDocument, val f: Fonts, val footer: String) {
        private var cs: PDPageContentStream? = null
        private var pageNo = 0
        private var y = MARGIN

        private fun newPage() {
            closePage()
            val p = PDPage(PDRectangle.A4)
            doc.addPage(p)
            cs = PDPageContentStream(doc, p)
            pageNo++
            y = MARGIN
        }

        private fun closePage() {
            val c = cs ?: return
            put(c, "$footer · hal. $pageNo", f.regular, 8.5f, MARGIN, PAGE_H - 24f, MUTED)
            c.close()
            cs = null
        }

        fun finish() {
            if (cs == null) newPage()
            closePage()
        }

        private fun ensure(h: Float) {
            if (cs == null) newPage()
            if (y + h > PAGE_H - MARGIN) newPage()
        }

        /** Tulis satu baris; [baselineFromTop] diukur dari atas halaman. */
        private fun put(c: PDPageContentStream, text: String, font: PDFont, size: Float, x: Float, baselineFromTop: Float, rgb: FloatArray) {
            if (text.isEmpty()) return
            c.beginText()
            c.setFont(font, size)
            c.setNonStrokingColor(rgb[0], rgb[1], rgb[2])
            c.newLineAtOffset(x, PAGE_H - baselineFromTop)
            c.showText(f.safe(font, text))
            c.endText()
        }

        private fun wrap(text: String, font: PDFont, size: Float, width: Float): List<String> {
            val lines = ArrayList<String>()
            for (para in text.split('\n')) {
                var cur = ""
                for (word in para.split(' ').filter { it.isNotEmpty() }) {
                    val trial = if (cur.isEmpty()) word else "$cur $word"
                    if (f.width(font, trial, size) <= width) { cur = trial; continue }
                    if (cur.isNotEmpty()) lines += cur
                    // Kata lebih lebar dari kolom: potong per huruf.
                    var w = word
                    while (f.width(font, w, size) > width && w.length > 1) {
                        var k = w.length - 1
                        while (k > 1 && f.width(font, w.substring(0, k), size) > width) k--
                        lines += w.substring(0, k)
                        w = w.substring(k)
                    }
                    cur = w
                }
                lines += cur
            }
            return lines
        }

        private fun text(text: String, font: PDFont, size: Float, rgb: FloatArray = DARK, after: Float = 4f) {
            val lead = size * 1.45f
            for (line in wrap(text, font, size, CONTENT_W)) {
                ensure(lead)
                put(cs!!, line, font, size, MARGIN, y + size, rgb)
                y += lead
            }
            y += after
        }

        fun draw(b: Block) {
            when (b) {
                is Block.Title -> text(b.text, f.bold, 18f, after = 10f)
                is Block.Heading -> {
                    ensure(40f)
                    y += if (b.level >= 2) 4f else 10f
                    text(b.text, f.bold, if (b.level >= 2) 11.5f else 13f, after = if (b.level >= 2) 3f else 6f)
                }
                is Block.Paragraph -> text(b.text, f.regular, 10.5f, if (b.muted) MUTED else DARK)
                is Block.Field -> text("${b.label}: ${b.value}", f.regular, 10.5f, after = 2f)
                is Block.Table -> table(b)
                is Block.Image -> text("[${b.caption}]", f.regular, 10f, MUTED)
            }
        }

        private fun table(t: Block.Table) {
            val widths = t.weights.map { it * CONTENT_W }
            val pad = 4f
            val size = 10.5f
            val lead = size * 1.4f
            fun row(cells: List<String>, header: Boolean) {
                val font = if (header) f.bold else f.regular
                val lines = cells.mapIndexed { i, c -> wrap(c, font, size, widths[i] - 2 * pad) }
                val h = lines.maxOf { it.size.coerceAtLeast(1) } * lead + 2 * pad
                ensure(h)
                val c = cs!!
                var x = MARGIN
                val bottom = PAGE_H - y - h
                for ((i, ls) in lines.withIndex()) {
                    val w = widths[i]
                    if (header) {
                        c.setNonStrokingColor(HEAD_FILL[0], HEAD_FILL[1], HEAD_FILL[2])
                        c.addRect(x, bottom, w, h)
                        c.fill()
                    }
                    c.setStrokingColor(LINE[0], LINE[1], LINE[2])
                    c.setLineWidth(0.6f)
                    c.addRect(x, bottom, w, h)
                    c.stroke()
                    ls.forEachIndexed { j, line -> put(c, line, font, size, x + pad, y + pad + size + j * lead, DARK) }
                    x += w
                }
                y += h
            }
            row(t.headers, header = true)
            t.rows.forEach { row(it, header = false) }
            y += 8f
        }
    }
}
