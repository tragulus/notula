package com.nousfercorp.triferNoter.export

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Penulis DOCX minimal (Office Open XML) tanpa pustaka tambahan: satu dokumen dengan judul, subjudul, paragraf,
 * dan tabel bergaris. Foto tidak disisipkan; dicantumkan sebagai keterangan (foto ada di PDF dan Paket ZIP).
 */
object DocxWriter {
    fun write(blocks: List<Block>, out: File) {
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            fun put(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put("[Content_Types].xml", CONTENT_TYPES)
            put("_rels/.rels", RELS)
            put("word/document.xml", document(blocks))
        }
    }

    private fun document(blocks: List<Block>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
        for (b in blocks) {
            when (b) {
                is Block.Title -> para(b.text, size = 32, bold = true, after = 160)
                is Block.Heading -> if (b.level >= 2) para(b.text, size = 23, bold = true, before = 160, after = 60)
                    else para(b.text, size = 26, bold = true, before = 280, after = 100)
                is Block.Paragraph -> para(b.text, size = 22, color = if (b.muted) "777777" else null, after = 80)
                is Block.Field -> {
                    append("""<w:p><w:pPr><w:spacing w:after="40"/></w:pPr>""")
                    run("${b.label}: ", 22, bold = true)
                    run(b.value, 22)
                    append("</w:p>")
                }
                is Block.Table -> table(b)
                is Block.Image -> para("[${b.caption}]", size = 20, color = "777777", after = 60)
            }
        }
        append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/>""")
        append("""<w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="708" w:footer="708" w:gutter="0"/>""")
        append("</w:sectPr></w:body></w:document>")
    }

    private fun StringBuilder.para(
        text: String, size: Int, bold: Boolean = false, color: String? = null, before: Int = 0, after: Int = 0,
    ) {
        append("""<w:p><w:pPr><w:spacing w:before="$before" w:after="$after"/></w:pPr>""")
        run(text, size, bold, color)
        append("</w:p>")
    }

    private fun StringBuilder.run(text: String, size: Int, bold: Boolean = false, color: String? = null) {
        append("<w:r><w:rPr>")
        append("""<w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Calibri"/>""")
        if (bold) append("<w:b/>")
        if (color != null) append("""<w:color w:val="$color"/>""")
        append("""<w:sz w:val="$size"/><w:szCs w:val="$size"/></w:rPr>""")
        append("""<w:t xml:space="preserve">""").append(esc(text)).append("</w:t></w:r>")
    }

    private fun StringBuilder.table(t: Block.Table) {
        val total = 9638 // lebar isi A4 dengan margin 2 cm, dalam twip
        val widths = t.weights.map { (it * total).toInt() }
        append("<w:tbl><w:tblPr>")
        append("""<w:tblW w:w="$total" w:type="dxa"/>""")
        append("<w:tblBorders>")
        for (side in listOf("top", "left", "bottom", "right", "insideH", "insideV")) {
            append("""<w:$side w:val="single" w:sz="4" w:space="0" w:color="BBBBBB"/>""")
        }
        append("</w:tblBorders>")
        append("""<w:tblCellMar><w:left w:w="80" w:type="dxa"/><w:right w:w="80" w:type="dxa"/></w:tblCellMar>""")
        append("</w:tblPr><w:tblGrid>")
        widths.forEach { append("""<w:gridCol w:w="$it"/>""") }
        append("</w:tblGrid>")
        fun row(cells: List<String>, header: Boolean) {
            append("<w:tr>")
            cells.forEachIndexed { i, c ->
                append("""<w:tc><w:tcPr><w:tcW w:w="${widths.getOrElse(i) { 1000 }}" w:type="dxa"/>""")
                if (header) append("""<w:shd w:val="clear" w:color="auto" w:fill="F2F2F2"/>""")
                append("</w:tcPr>")
                para(c, size = 20, bold = header, before = 40, after = 40)
                append("</w:tc>")
            }
            append("</w:tr>")
        }
        row(t.headers, header = true)
        t.rows.forEach { row(it, header = false) }
        append("</w:tbl>")
        append("""<w:p><w:pPr><w:spacing w:after="80"/></w:pPr></w:p>""")
    }

    private fun esc(s: String): String = buildString(s.length) {
        for (ch in s) {
            when {
                ch == '&' -> append("&amp;")
                ch == '<' -> append("&lt;")
                ch == '>' -> append("&gt;")
                ch == '"' -> append("&quot;")
                ch == '\t' || ch == '\n' -> append(' ')
                ch < ' ' -> {}
                else -> append(ch)
            }
        }
    }

    private const val CONTENT_TYPES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>"""

    private const val RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>"""
}
