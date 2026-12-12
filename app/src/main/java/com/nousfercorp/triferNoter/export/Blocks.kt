package com.nousfercorp.triferNoter.export

import java.io.File

// Notula 0.2.15: dipisah dari ExportDocument.kt (yang memakai tabel Room) agar DocxWriter bisa dipakai juga di Mac
// (berkas ini dan DocxWriter.kt disalin ke :desktop saat build).

/** Blok isi dokumen ekspor; dirender ke DOCX dan PDF oleh [DocxWriter] dan [PdfWriter]. */
sealed interface Block {
    data class Title(val text: String) : Block
    /** [level] 2 (0.2.16): subjudul, misalnya satu topik di bawah Pembahasan. */
    data class Heading(val text: String, val level: Int = 1) : Block
    data class Paragraph(val text: String, val muted: Boolean = false) : Block
    data class Field(val label: String, val value: String) : Block
    data class Table(val headers: List<String>, val rows: List<List<String>>, val weights: List<Float>) : Block
    data class Image(val file: File, val caption: String) : Block
}
