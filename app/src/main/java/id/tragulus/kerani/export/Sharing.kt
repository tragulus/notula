package id.tragulus.kerani.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/** Notula: tulis berkas ekspor ke cache/exports dan buka menu Bagikan Android. */
object Sharing {
    fun exportDir(context: Context): File = File(context.cacheDir, "exports").apply {
        mkdirs()
        // Bersihkan ekspor lama (lebih dari sehari).
        listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24L * 3600 * 1000 }?.forEach { it.delete() }
    }

    fun share(context: Context, file: File, mime: String, title: String) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file, title)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TITLE, title)
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    const val MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val MIME_PDF = "application/pdf"
    const val MIME_MD = "text/markdown"
    const val MIME_WAV = "audio/wav"
    const val MIME_ZIP = "application/zip"
}
