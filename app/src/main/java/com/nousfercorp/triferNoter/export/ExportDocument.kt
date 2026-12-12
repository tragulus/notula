package com.nousfercorp.triferNoter.export

import com.nousfercorp.triferNoter.data.db.ActionItem
import com.nousfercorp.triferNoter.data.db.FieldKind
import com.nousfercorp.triferNoter.data.db.FieldNote
import com.nousfercorp.triferNoter.data.db.MeetingNote
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.data.db.Segment
import com.nousfercorp.triferNoter.data.db.SpeakerName
import com.nousfercorp.triferNoter.util.formatClock
import com.nousfercorp.triferNoter.util.formatDurationShort
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Blok isi dokumen ekspor; dirender ke DOCX dan PDF oleh [DocxWriter] dan [PdfWriter]. */
sealed interface Block {
    data class Title(val text: String) : Block
    data class Heading(val text: String) : Block
    data class Paragraph(val text: String, val muted: Boolean = false) : Block
    data class Field(val label: String, val value: String) : Block
    data class Table(val headers: List<String>, val rows: List<List<String>>, val weights: List<Float>) : Block
    data class Image(val file: File, val caption: String) : Block
}

/** Semua data satu rekaman yang dibutuhkan ekspor dan Paket AI. */
data class MeetingData(
    val recording: Recording,
    val note: MeetingNote?,
    val actions: List<ActionItem>,
    val fieldNotes: List<FieldNote>,
    val segments: List<Segment>,
    val speakerNames: List<SpeakerName>,
) {
    fun speakerName(speaker: Int?): String? =
        speaker?.let { s -> speakerNames.firstOrNull { it.speaker == s }?.name ?: "Pembicara ${s + 1}" }

    /** Notula 0.2.10: nama pembicara yang benar-benar muncul di transkrip, urut pertama kali bicara. */
    val activeSpeakerNames: List<String>
        get() = segments.filter { it.text.isNotBlank() }.sortedBy { it.startMs }.mapNotNull { it.speaker }.distinct()
            .mapNotNull { speakerName(it) }.distinct()

    val dateText: String get() = DATE.format(Instant.ofEpochMilli(recording.createdAt).atZone(ZoneId.systemDefault()))
    val durationText: String get() = formatDurationShort(recording.durationMs)

    companion object {
        val DATE: DateTimeFormatter =
            DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, HH.mm", Locale.forLanguageTag("id-ID"))
    }
}

/** Isi field catatan lapangan dalam satu baris teks. */
fun FieldNote.describe(): String = when (runCatching { FieldKind.valueOf(kind) }.getOrNull()) {
    FieldKind.FOTO -> "Foto" + if (text.isNotBlank()) ": $text" else ""
    FieldKind.LOKASI -> "Lokasi: " + locationText() + if (text.isNotBlank()) " ($text)" else ""
    else -> text
}

fun FieldNote.locationText(): String =
    if (latitude != null && longitude != null) "%.5f, %.5f".format(Locale.US, latitude, longitude) else "-"

object ExportDocument {
    /** Susun dokumen notulen sesuai konsep 4.3. */
    fun build(d: MeetingData, includeTranscript: Boolean, includePhotos: Boolean): List<Block> {
        val n = d.note
        val out = ArrayList<Block>()
        out += Block.Title(d.recording.title.trim())
        out += Block.Field("Tanggal", d.dateText)
        out += Block.Field("Durasi", d.durationText)
        if (!n?.place.isNullOrBlank()) out += Block.Field("Tempat", n!!.place.trim())
        val participants = n?.participants?.takeIf { it.isNotBlank() }
            ?: d.activeSpeakerNames.joinToString(", ").takeIf { it.isNotBlank() }
        if (participants != null) out += Block.Field("Peserta", participants.trim())

        fun section(title: String, body: String?) {
            out += Block.Heading(title)
            val text = body?.trim().orEmpty()
            if (text.isEmpty()) out += Block.Paragraph("-", muted = true)
            else text.split('\n').filter { it.isNotBlank() }.forEach { out += Block.Paragraph(it.trim()) }
        }
        section("Pembahasan", n?.discussion)
        section("Keputusan", n?.decisions)

        out += Block.Heading("Tindak Lanjut")
        if (d.actions.isEmpty()) {
            out += Block.Paragraph("-", muted = true)
        } else {
            out += Block.Table(
                headers = listOf("No", "Tugas", "Penanggung jawab", "Tenggat"),
                rows = d.actions.mapIndexed { i, a -> listOf("${i + 1}", a.task, a.owner.ifBlank { "-" }, a.due.ifBlank { "-" }) },
                weights = listOf(0.08f, 0.52f, 0.22f, 0.18f),
            )
        }
        section("Hal Terbuka", n?.openIssues)

        if (d.fieldNotes.isNotEmpty()) {
            out += Block.Heading("Catatan Lapangan")
            out += Block.Table(
                headers = listOf("Menit", "Catatan"),
                rows = d.fieldNotes.map { listOf(formatClock(it.timeMs), it.describe()) },
                weights = listOf(0.18f, 0.82f),
            )
            if (includePhotos) {
                d.fieldNotes.filter { it.photoPath != null && File(it.photoPath).exists() }.forEach {
                    out += Block.Image(File(it.photoPath!!), "Foto menit ${formatClock(it.timeMs)}" + if (it.text.isNotBlank()) ": ${it.text}" else "")
                }
            }
        }

        if (includeTranscript && d.segments.isNotEmpty()) {
            out += Block.Heading("Lampiran: Transkrip")
            out += Block.Paragraph("Transkrip dibuat otomatis dari rekaman suara dan mungkin memuat salah dengar.", muted = true)
            for (s in d.segments.filter { it.text.isNotBlank() }) {
                val who = d.speakerName(s.speaker)?.let { "$it: " }.orEmpty()
                out += Block.Paragraph("[${formatClock(s.startMs)}] $who${s.text.trim()}")
            }
        }
        return out
    }

    /** Nama berkas aman dari judul rekaman. */
    fun fileName(title: String, ext: String): String {
        val base = title.trim().replace(Regex("[^\\p{L}\\p{N} _-]+"), "").replace(Regex("\\s+"), " ").trim().take(60)
        return (base.ifBlank { "Notula" }) + "." + ext
    }
}
