package id.tragulus.kerani.export

import android.content.Context
import id.tragulus.kerani.ai.AiTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class ExportFormat { DOCX, PDF, AUDIO, AI_MD, AI_ZIP }

/** Notula: buat berkas ekspor lalu buka menu Bagikan. */
object Exporter {
    suspend fun export(
        context: Context,
        data: MeetingData,
        format: ExportFormat,
        includeTranscript: Boolean = true,
        template: AiTemplate = AiTemplate.MEETING,
        customPrompt: String = "",
    ): File = withContext(Dispatchers.IO) {
        val dir = Sharing.exportDir(context)
        val title = data.recording.title
        when (format) {
            ExportFormat.DOCX -> File(dir, ExportDocument.fileName(title, "docx")).also {
                DocxWriter.write(ExportDocument.build(data, includeTranscript, includePhotos = false), it)
            }
            ExportFormat.PDF -> File(dir, ExportDocument.fileName(title, "pdf")).also {
                PdfWriter.write(ExportDocument.build(data, includeTranscript, includePhotos = true), it, "Kerani · ${title.trim()}")
            }
            // Dibagikan langsung dari tempatnya: rekaman panjang tidak disalin dulu.
            ExportFormat.AUDIO -> File(checkNotNull(data.recording.audioPath)).also { check(it.exists()) { it.name } }
            ExportFormat.AI_MD -> File(dir, ExportDocument.fileName("$title - Paket AI", "md")).also {
                it.writeText(AiPackage.markdown(data, template, customPrompt))
            }
            ExportFormat.AI_ZIP -> File(dir, ExportDocument.fileName("$title - Paket AI", "zip")).also {
                AiPackage.zip(data, template, customPrompt, it)
            }
        }
    }

    fun mime(format: ExportFormat): String = when (format) {
        ExportFormat.DOCX -> Sharing.MIME_DOCX
        ExportFormat.PDF -> Sharing.MIME_PDF
        ExportFormat.AUDIO -> Sharing.MIME_WAV
        ExportFormat.AI_MD -> Sharing.MIME_MD
        ExportFormat.AI_ZIP -> Sharing.MIME_ZIP
    }
}
