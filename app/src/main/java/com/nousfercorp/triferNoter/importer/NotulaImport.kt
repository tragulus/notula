package com.nousfercorp.triferNoter.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.nousfercorp.triferNoter.data.db.ActionItem
import com.nousfercorp.triferNoter.data.db.AppDatabase
import com.nousfercorp.triferNoter.data.db.FieldKind
import com.nousfercorp.triferNoter.data.db.FieldNote
import com.nousfercorp.triferNoter.data.db.MeetingNote
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.data.db.RecordingStatus
import com.nousfercorp.triferNoter.data.db.Segment
import com.nousfercorp.triferNoter.data.db.SpeakerName
import com.nousfercorp.triferNoter.util.ProcessLog
import id.tragulus.notula.core.NotesFormat
import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.NotulaFile
import java.io.File

/**
 * Notula 0.2.15: buka berkas .notula (mis. hasil Ekspor di Notula Mac) di HP. Transkrip, nama pembicara, catatan
 * rapat, dan tindak lanjut masuk apa adanya, tanpa transkripsi ulang. Audio WAV di dalamnya disalin ke penyimpanan app.
 */
object NotulaImport {
    /** True bila [uri] tampak seperti berkas .notula (dari namanya). */
    fun isNotula(context: Context, uri: Uri): Boolean =
        displayName(context, uri)?.endsWith(".${NotulaFile.EXTENSION}", ignoreCase = true) == true

    /** Impor; kembalikan id rekaman baru. */
    suspend fun import(context: Context, db: AppDatabase, uri: Uri): Long {
        val tmp = File(context.cacheDir, "impor-${System.currentTimeMillis()}.notula")
        try {
            context.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                ?: error("Berkas tidak bisa dibaca")
            val doc = tmp.inputStream().use { NotulaFile.read(it) }
            val id = db.withTransaction { insert(db, doc) }
            val dir = File(context.filesDir, "recordings").apply { mkdirs() }
            val wav = File(dir, "$id.wav")
            val hasAudio = tmp.inputStream().use { NotulaFile.extractAudio(it, doc.meta.audioEntry, wav) }
            if (hasAudio) db.recordingDao().getById(id)?.let { db.recordingDao().update(it.copy(audioPath = wav.absolutePath)) }
            ProcessLog.log(
                "impor",
                ".notula dari ${doc.meta.sourceDevice.ifBlank { "perangkat lain" }}: ${doc.segments.size} segmen, " +
                    "audio ${if (hasAudio) "ada" else "tidak ada"}",
            )
            return id
        } finally {
            tmp.delete()
        }
    }

    private suspend fun insert(db: AppDatabase, doc: NotulaDocument): Long {
        val id = db.recordingDao().insert(
            Recording(
                title = doc.meta.title.ifBlank { "Rekaman impor" },
                createdAt = doc.meta.createdAtEpochMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
                durationMs = doc.meta.durationMs,
                status = RecordingStatus.SELESAI.name,
            ),
        )
        fillChildren(db, id, doc, keep = null)
        return id
    }

    /**
     * Isi transkrip, nama pembicara, catatan rapat, tindak lanjut, dan catatan lapangan rekaman [id] dari [doc].
     * 0.3.0: dipakai juga sinkron Wi-Fi; [keep] = catatan rapat lama yang kolom khusus HP-nya (tempat, masalah terbuka)
     * dipertahankan.
     */
    suspend fun fillChildren(db: AppDatabase, id: Long, doc: NotulaDocument, keep: MeetingNote?) {
        val segs = doc.segments.filter { it.text.isNotBlank() }.map {
            Segment(recordingId = id, startMs = it.startMs, endMs = it.endMs, text = it.text.trim(), edited = it.edited, speaker = it.speakerId)
        }
        if (segs.isNotEmpty()) db.segmentDao().insertAll(segs)
        for (s in doc.speakers) {
            if (s.name.isNotBlank()) db.speakerDao().upsertName(SpeakerName(recordingId = id, speaker = s.id, name = s.name))
        }
        val n = doc.notes
        val participants = doc.speakingParticipants.map { it.name }.filter { it.isNotBlank() }.joinToString(", ")
        if (n.summary.isNotBlank() || n.decisions.isNotEmpty() || participants.isNotBlank() || keep != null) {
            db.meetingNoteDao().upsert(
                MeetingNote(
                    recordingId = id,
                    place = keep?.place.orEmpty(),
                    participants = participants.ifBlank { keep?.participants.orEmpty() },
                    // 0.2.16: ringkasan dan Pembahasan per topik dari Mac (Markdown) jadi teks polos berbutir untuk HP.
                    discussion = NotesFormat.toPlain(n.summary).trim(),
                    decisions = n.decisions.filter { it.isNotBlank() }.joinToString("\n") { it.trim() },
                    openIssues = keep?.openIssues.orEmpty(),
                ),
            )
        }
        val actions = n.actionItems.filter { it.text.isNotBlank() }.mapIndexed { i, a ->
            val x = NotesFormat.action(a)
            ActionItem(recordingId = id, task = x.task + NotesFormat.cite(x.atMs), owner = x.owner, due = x.due, position = i)
        }
        if (actions.isNotEmpty()) db.meetingNoteDao().insertActions(actions)
        for (f in n.fieldNotes.filter { it.text.isNotBlank() || (it.latitude != null && it.longitude != null) }) {
            db.fieldNoteDao().insert(
                FieldNote(
                    recordingId = id,
                    timeMs = f.atMs,
                    kind = if (f.latitude != null && f.longitude != null && f.text.isBlank()) FieldKind.LOKASI.name else FieldKind.CATATAN.name,
                    text = f.text.trim(),
                    latitude = f.latitude,
                    longitude = f.longitude,
                ),
            )
        }
    }

    private val dueRe = Regex("""\s*\(tenggat:\s*([^)]*)\)""", RegexOption.IGNORE_CASE)

    /** Notula Mac menulis tenggat di dalam teks tugas, "... (tenggat: Jumat)"; pisahkan ke kolom Tenggat HP. */
    fun splitDue(text: String): Pair<String, String> {
        val m = dueRe.find(text) ?: return text.trim() to ""
        return text.removeRange(m.range).trim() to m.groupValues[1].trim()
    }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
}
