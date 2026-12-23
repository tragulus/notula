package com.nousfercorp.triferNoter.sync

import android.content.Context
import androidx.room.withTransaction
import com.nousfercorp.triferNoter.NoterApp
import com.nousfercorp.triferNoter.data.db.AppDatabase
import com.nousfercorp.triferNoter.data.db.FieldKind
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.data.db.RecordingStatus
import com.nousfercorp.triferNoter.data.db.Term
import com.nousfercorp.triferNoter.glossary.Glossary
import com.nousfercorp.triferNoter.importer.NotulaImport
import id.tragulus.notula.core.ActionItem
import id.tragulus.notula.core.EditedSegments
import id.tragulus.notula.core.FieldNote
import id.tragulus.notula.core.MeetingNotes
import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.RecordingMeta
import id.tragulus.notula.core.Speaker
import id.tragulus.notula.core.TranscriptSegment
import id.tragulus.notula.core.sync.GlossaryTerm
import id.tragulus.notula.core.sync.SyncBook
import id.tragulus.notula.core.sync.SyncLogic
import id.tragulus.notula.core.sync.SyncStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.UUID

/**
 * Notula 0.3.0: rekaman HP (Room) dilihat dari sinkron. Id rekaman HP berupa angka; id sinkron (teks, sama di HP dan
 * komputer) dipetakan di [SyncBook]. Dipanggil dari thread sinkron (bukan thread utama).
 */
class AndroidSyncStore(context: Context, private val db: AppDatabase, override val book: SyncBook) : SyncStore {
    private val app = context.applicationContext
    override val tempDir: File = File(app.cacheDir, "sinkron")
    private val recDir: File get() = File(app.filesDir, "recordings").apply { mkdirs() }

    private val busyStates = setOf(
        RecordingStatus.MEREKAM.name, RecordingStatus.MENTRANSKRIP.name,
        RecordingStatus.FINALISASI.name, RecordingStatus.MERAPIKAN.name,
    )

    private fun <T> io(block: suspend () -> T): T = runBlocking { block() }
    private fun localId(syncId: String): Long? = book.localOf(syncId)?.toLongOrNull()

    /** Id sinkron untuk rekaman HP [localId]; dibuat bila belum ada. */
    fun syncIdOf(localId: Long): String =
        book.syncOf(localId.toString()) ?: UUID.randomUUID().toString().also { book.mapId(it, localId.toString()); book.flush() }

    override fun ids(): List<String> = io {
        val all = db.syncDao().allRecordings()
        // 0.3.4: id rekaman di Sampah tetap dipetakan, supaya tersambung lagi bila dikembalikan.
        val present = db.syncDao().allIds().map { it.toString() }.toSet()
        for ((s, l) in book.idMap()) if (l !in present) book.unmapId(s)
        all.map { syncIdOf(it.id) }
    }

    override fun read(id: String): NotulaDocument? = io {
        val lid = localId(id)?.takeIf { !db.trashDao().contains(it) } ?: return@io null
        val r = db.recordingDao().getById(lid) ?: return@io null
        val note = db.meetingNoteDao().get(lid)
        NotulaDocument(
            meta = RecordingMeta(title = r.title, createdAtEpochMs = r.createdAt, durationMs = r.durationMs, sourceDevice = "HP", audioEntry = "audio.wav"),
            segments = db.segmentDao().getAll(lid).filter { it.text.isNotBlank() }.map { TranscriptSegment(it.startMs, it.endMs, it.text, it.speaker, edited = it.edited) },
            speakers = db.speakerDao().getNames(lid).filter { it.name.isNotBlank() }.map { Speaker(it.speaker, it.name) },
            notes = MeetingNotes(
                summary = note?.discussion.orEmpty(),
                decisions = note?.decisions.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() },
                actionItems = db.meetingNoteDao().getActions(lid).filter { it.task.isNotBlank() }.map { ActionItem(text = it.task, owner = it.owner, dueText = it.due) },
                fieldNotes = db.fieldNoteDao().getAll(lid).filter { it.kind != FieldKind.FOTO.name }
                    .map { FieldNote(atMs = it.timeMs, text = it.text, latitude = it.latitude, longitude = it.longitude) },
            ),
        )
    }

    override fun audio(id: String): File? = io {
        localId(id)?.let { db.recordingDao().getById(it) }?.audioPath?.let(::File)?.takeIf { it.isFile }
    }

    override fun busy(id: String): Boolean = io {
        val r = localId(id)?.let { db.recordingDao().getById(it) }
        r != null && r.status in busyStates
    }

    override fun write(id: String, doc: NotulaDocument, audio: File?) {
        io {
            val existing = localId(id)?.let { db.recordingDao().getById(it) }
            val title = doc.meta.title.ifBlank { "Rekaman dari komputer" }
            val created = doc.meta.createdAtEpochMs.takeIf { it > 0 } ?: System.currentTimeMillis()
            val rid = db.withTransaction {
                if (existing != null) {
                    val keep = db.meetingNoteDao().get(existing.id)
                    db.recordingDao().update(
                        existing.copy(title = title, createdAt = created, durationMs = doc.meta.durationMs.takeIf { it > 0 } ?: existing.durationMs, status = RecordingStatus.SELESAI.name, error = null),
                    )
                    // 0.3.4: isi baru dari komputer mengeluarkan rekaman dari Sampah, dan tanda koreksi dipertahankan.
                    db.trashDao().takeOut(existing.id)
                    val old = db.segmentDao().getAll(existing.id).map { TranscriptSegment(it.startMs, it.endMs, it.text, edited = it.edited) }
                    val merged = doc.copy(segments = EditedSegments.restoreFlags(old, doc.segments))
                    db.syncDao().clearSegments(existing.id)
                    db.syncDao().clearSpeakerNames(existing.id)
                    db.syncDao().clearActions(existing.id)
                    db.syncDao().clearFieldNotes(existing.id)
                    NotulaImport.fillChildren(db, existing.id, merged, keep)
                    existing.id
                } else {
                    val nid = db.recordingDao().insert(Recording(title = title, createdAt = created, durationMs = doc.meta.durationMs, status = RecordingStatus.SELESAI.name))
                    NotulaImport.fillChildren(db, nid, doc, keep = null)
                    nid
                }
            }
            book.mapId(id, rid.toString())
            book.flush()
            if (audio != null && audio.isFile) {
                val dest = File(recDir, "$rid.wav")
                val tmp = File(recDir, "$rid.wav.sinkron")
                if (!audio.renameTo(tmp)) audio.copyTo(tmp, overwrite = true)
                if (!tmp.renameTo(dest)) { dest.delete(); tmp.renameTo(dest) }
                db.recordingDao().getById(rid)?.let { db.recordingDao().update(it.copy(audioPath = dest.absolutePath)) }
            }
        }
    }

    override fun delete(id: String) {
        io {
            // 0.3.4: masuk Sampah, tidak langsung hilang.
            val r = localId(id)?.let { db.recordingDao().getById(it) } ?: return@io
            (app as NoterApp).container.recordings.trash(r.id)
        }
    }

    override fun glossary(): List<GlossaryTerm> = io {
        db.termDao().getAll().map { GlossaryTerm(it.term, Glossary.variantsOf(it)) }
    }

    override fun mergeGlossary(terms: List<GlossaryTerm>) {
        io {
            for (t in terms) {
                val existing = db.termDao().findByTerm(t.term.trim())
                if (existing == null) {
                    db.termDao().insert(Term(term = t.term.trim(), variants = t.variants.joinToString("\n")))
                } else {
                    val merged = SyncLogic.union(listOf(GlossaryTerm(existing.term, Glossary.variantsOf(existing))), listOf(t)).first().variants
                    if (merged.size != Glossary.variantsOf(existing).size) db.termDao().update(existing.copy(variants = merged.joinToString("\n")))
                }
            }
        }
    }
}
