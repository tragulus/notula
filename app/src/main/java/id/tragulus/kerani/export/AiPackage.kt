package id.tragulus.kerani.export

import id.tragulus.kerani.asr.Doubts
import id.tragulus.kerani.ai.AiExportBuilder
import id.tragulus.kerani.ai.AiPrompts
import id.tragulus.kerani.ai.AiTemplate
import id.tragulus.kerani.util.formatClock
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Notula: Paket AI satu berkas (konsep 4.6). Prompt di atas, info rapat, catatan lapangan, lalu transkrip lengkap
 * dengan nama pembicara dan cap waktu. Varian ZIP menyertakan foto lapangan di folder foto/.
 */
object AiPackage {
    fun markdown(d: MeetingData, template: AiTemplate, customPrompt: String, photoNames: Map<Long, String> = emptyMap()): String =
        buildString {
            val prompt = AiExportBuilder.promptFor(template, customPrompt, d.recording.title.trim(), d.dateText, d.durationText)
            if (prompt.isNotBlank()) {
                append("# Tugas untuk AI\n\n").append(prompt.trim()).append("\n\n")
                append(AiPrompts.guidance(d.glossaryTerms, d.participantNames)).append("\n\n")
                append("Gunakan info rapat, catatan lapangan, dan transkrip di bawah ini.\n\n")
            }
            append("# Info rapat\n\n")
            append("- Judul: ").append(d.recording.title.trim()).append('\n')
            append("- Tanggal: ").append(d.dateText).append('\n')
            append("- Durasi: ").append(d.durationText).append('\n')
            d.note?.place?.takeIf { it.isNotBlank() }?.let { append("- Tempat: ").append(it.trim()).append('\n') }
            val participants = d.note?.participants?.takeIf { it.isNotBlank() }
                ?: d.activeSpeakerNames.joinToString(", ").takeIf { it.isNotBlank() }
            participants?.let { append("- Peserta: ").append(it.trim()).append('\n') }
            append('\n')

            val n = d.note
            fun section(title: String, body: String?) {
                if (body.isNullOrBlank()) return
                append("## ").append(title).append(" (catatan pengguna)\n\n").append(body.trim()).append("\n\n")
            }
            section("Pembahasan", n?.discussion)
            section("Keputusan", n?.decisions)
            if (d.actions.isNotEmpty()) {
                append("## Tindak lanjut (catatan pengguna)\n\n")
                append("| No | Tugas | Penanggung jawab | Tenggat |\n|---|---|---|---|\n")
                d.actions.forEachIndexed { i, a ->
                    append("| ${i + 1} | ${cell(a.task)} | ${cell(a.owner.ifBlank { "-" })} | ${cell(a.due.ifBlank { "-" })} |\n")
                }
                append('\n')
            }
            section("Hal terbuka", n?.openIssues)

            if (d.fieldNotes.isNotEmpty()) {
                append("# Catatan lapangan\n\n")
                for (f in d.fieldNotes) {
                    append("- [").append(formatClock(f.timeMs)).append("] ").append(f.describe())
                    photoNames[f.id]?.let { append(" (berkas: foto/").append(it).append(")") }
                    append('\n')
                }
                append('\n')
            }

            append("# Transkrip\n\n")
            append("Transkrip dibuat otomatis; nama orang dan istilah bisa salah dengar.\n\n")
            val marked = d.segments.map { it.copy(text = Doubts.annotate(it.text, it.doubts)) }
            if (marked != d.segments) append(Doubts.AI_NOTE).append("\n\n")
            for (s in TranscriptParagraphs.merge(marked)) {
                append('[').append(formatClock(s.startMs)).append("] ")
                d.speakerName(s.speaker)?.let { append(it).append(": ") }
                append(s.text.trim()).append('\n')
            }
        }

    /** Tulis Paket ZIP: paket.md + foto/. */
    fun zip(d: MeetingData, template: AiTemplate, customPrompt: String, out: File) {
        val photos = d.fieldNotes.filter { it.photoPath != null && File(it.photoPath).exists() }
        val names = photos.mapIndexed { i, f -> f.id to "foto-%02d-%s.jpg".format(i + 1, formatClock(f.timeMs).replace(':', '.')) }.toMap()
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("paket.md"))
            zip.write(markdown(d, template, customPrompt, names).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for (f in photos) {
                zip.putNextEntry(ZipEntry("foto/" + names.getValue(f.id)))
                File(f.photoPath!!).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun cell(s: String) = s.replace('|', '/').replace('\n', ' ').trim()
}
