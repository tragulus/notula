package id.tragulus.kerani.data

import id.tragulus.kerani.speakers.MergeUndo
import id.tragulus.kerani.speakers.SpeakerMerge
import id.tragulus.kerani.speakers.SpeakerNames
import androidx.room.withTransaction
import id.tragulus.kerani.data.db.ActionItem
import id.tragulus.kerani.data.db.AppDatabase
import id.tragulus.kerani.data.db.FieldNote
import id.tragulus.kerani.data.db.MeetingNote
import id.tragulus.kerani.data.db.SearchHit
import id.tragulus.kerani.data.db.SpeakerName
import id.tragulus.kerani.data.db.Term
import id.tragulus.kerani.data.db.VoiceProfile
import id.tragulus.kerani.export.MeetingData
import id.tragulus.kerani.glossary.Glossary
import id.tragulus.kerani.speakers.Embeddings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

/** Notula 0.2.0: akses data untuk kamus, pencarian, catatan rapat, mode lapangan, dan pembicara. */
class NotulaRepository(private val db: AppDatabase) {

    // ---------------------------------------------------------------- kamus
    fun observeTerms(): Flow<List<Term>> = db.termDao().observeAll()

    suspend fun saveTerm(term: Term) {
        val clean = term.copy(term = term.term.trim(), variants = Glossary.variantsOf(term).joinToString("\n"))
        if (clean.term.isEmpty()) return
        if (clean.id == 0L) db.termDao().insert(clean) else db.termDao().update(clean)
    }

    suspend fun deleteTerm(term: Term) = db.termDao().delete(term)

    /** Tambah [variant] ke istilah [term]; istilah dibuat bila belum ada. */
    suspend fun addCorrection(variant: String, term: String) {
        val t = term.trim()
        val v = variant.trim()
        if (t.isEmpty() || v.isEmpty()) return
        val existing = db.termDao().findByTerm(t)
        if (existing == null) {
            db.termDao().insert(Term(term = t, variants = v))
        } else {
            val list = Glossary.variantsOf(existing)
            if (list.none { it.equals(v, ignoreCase = true) }) {
                db.termDao().update(existing.copy(variants = (list + v).joinToString("\n")))
            }
        }
    }

    /** Gabungkan isi berkas kamus. Mengembalikan jumlah istilah yang ditambah atau diperbarui. */
    suspend fun importTerms(text: String): Int {
        var n = 0
        for ((term, variants) in Glossary.parseText(text)) {
            val existing = db.termDao().findByTerm(term)
            if (existing == null) {
                db.termDao().insert(Term(term = term, variants = variants.joinToString("\n")))
                n++
            } else {
                val merged = (Glossary.variantsOf(existing) + variants).distinctBy { it.lowercase() }
                db.termDao().update(existing.copy(variants = merged.joinToString("\n")))
                n++
            }
        }
        return n
    }

    suspend fun exportTerms(): String = Glossary.exportText(db.termDao().getAll())

    /** Terapkan kamus ke transkrip yang sudah ada. Mengembalikan jumlah segmen yang berubah. */
    suspend fun applyGlossaryToAll(): Int = withContext(Dispatchers.IO) {
        val g = Glossary.load(db)
        if (g.isEmpty) return@withContext 0
        var changed = 0
        db.withTransaction {
            for (s in db.segmentDao().getAllRecordings()) {
                val fixed = g.apply(s.text)
                if (fixed != s.text) {
                    db.segmentDao().setTextQuiet(s.id, fixed)
                    changed++
                }
            }
        }
        changed
    }

    // ---------------------------------------------------------------- pencarian
    suspend fun search(raw: String): List<SearchHit> {
        val q = ftsQuery(raw) ?: return emptyList()
        return runCatching { db.segmentDao().searchHits(q) }.getOrDefault(emptyList())
    }

    /** Ubah teks bebas jadi kueri FTS4 aman: tiap kata dicari sebagai awalan, semua kata harus ada. */
    private fun ftsQuery(raw: String): String? {
        val words = raw.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        return words.joinToString(" ") { "$it*" }
    }

    // ---------------------------------------------------------------- catatan rapat
    fun observeNote(id: Long): Flow<MeetingNote?> = db.meetingNoteDao().observe(id)
    fun observeActions(id: Long): Flow<List<ActionItem>> = db.meetingNoteDao().observeActions(id)

    suspend fun saveNote(note: MeetingNote, actions: List<ActionItem>) = db.withTransaction {
        db.meetingNoteDao().upsert(note)
        db.meetingNoteDao().clearActions(note.recordingId)
        db.meetingNoteDao().insertActions(
            actions.filter { it.task.isNotBlank() }.mapIndexed { i, a ->
                a.copy(id = 0, recordingId = note.recordingId, task = a.task.trim(), owner = a.owner.trim(), due = a.due.trim(), position = i)
            },
        )
    }

    // ---------------------------------------------------------------- mode lapangan
    fun observeFieldNotes(id: Long): Flow<List<FieldNote>> = db.fieldNoteDao().observe(id)

    suspend fun addFieldNote(note: FieldNote) = db.fieldNoteDao().insert(note)

    suspend fun deleteFieldNote(note: FieldNote) = withContext(Dispatchers.IO) {
        note.photoPath?.let { runCatching { File(it).delete() } }
        db.fieldNoteDao().delete(note)
    }

    /** Kumpulkan semua data satu rekaman untuk ekspor dan Paket AI. */
    suspend fun meetingData(id: Long): MeetingData? = withContext(Dispatchers.IO) {
        val rec = db.recordingDao().getById(id) ?: return@withContext null
        MeetingData(
            recording = rec,
            note = db.meetingNoteDao().get(id),
            actions = db.meetingNoteDao().getActions(id),
            fieldNotes = db.fieldNoteDao().getAll(id),
            segments = db.segmentDao().getAll(id),
            speakerNames = db.speakerDao().getNames(id),
            glossaryTerms = db.termDao().getAll().map { t ->
                val variants = t.variants.lines().map { it.trim() }.filter { it.isNotEmpty() }
                if (variants.isEmpty()) t.term else "${t.term} (salah dengar: ${variants.joinToString(", ")})"
            },
            // Hanya orang di rekaman ini; profil suara dari rapat lain tidak ikut terkirim.
            participantNames = SpeakerNames.known(db.speakerDao().getNames(id).map { it.name }),
        )
    }

    // ---------------------------------------------------------------- pembicara & profil suara
    fun observeSpeakerNames(id: Long): Flow<List<SpeakerName>> = db.speakerDao().observeNames(id)
    fun observeProfiles(): Flow<List<VoiceProfile>> = db.speakerDao().observeProfiles()

    /** Ganti nama pembicara di satu rekaman; bila [saveProfile], sidik suaranya disimpan/digabung ke profil. */
    suspend fun renameSpeaker(recordingId: Long, speaker: Int, name: String, saveProfile: Boolean) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val dao = db.speakerDao()
        val current = dao.getName(recordingId, speaker)
        dao.upsertName(SpeakerName(recordingId, speaker, clean, current?.embedding))
        val emb = current?.embedding ?: return
        if (!saveProfile) return
        val existing = dao.findProfile(clean)
        if (existing == null) {
            dao.insertProfile(VoiceProfile(name = clean, embedding = emb))
        } else {
            val merged = Embeddings.merge(
                Embeddings.fromBytes(existing.embedding), existing.samples,
                Embeddings.fromBytes(emb),
            )
            dao.updateProfile(existing.copy(embedding = Embeddings.toBytes(merged), samples = existing.samples + 1))
        }
    }

    /** Jadikan semua label [picked] satu orang. Hasilnya untuk [undoMerge], atau null bila tidak ada yang digabung. */
    suspend fun mergeSpeakers(recordingId: Long, picked: Set<Int>): MergeUndo? = db.withTransaction {
        val segments = db.segmentDao().getAll(recordingId)
        val names = db.speakerDao().getNames(recordingId)
        val target = SpeakerMerge.target(picked, SpeakerMerge.rows(segments), names)
        val from = (picked - setOfNotNull(target)).toList()
        if (target == null || from.isEmpty()) return@withTransaction null
        db.segmentDao().moveSpeakers(recordingId, from, target)
        db.speakerDao().deleteNames(recordingId, from)
        MergeUndo(
            target,
            segments.filter { it.speaker in from }.associate { it.id to it.speaker!! },
            names.filter { it.speaker in from },
        )
    }

    /** Hanya kalimat yang masih di label gabungan yang dikembalikan. */
    suspend fun undoMerge(recordingId: Long, undo: MergeUndo) = db.withTransaction {
        val now = db.segmentDao().getAll(recordingId).associateBy { it.id }
        for ((id, speaker) in undo.labels) if (now[id]?.speaker == undo.target) db.segmentDao().setSpeaker(id, speaker)
        undo.names.forEach { db.speakerDao().upsertName(it) }
    }

    suspend fun renameProfile(profile: VoiceProfile, name: String) {
        if (name.isNotBlank()) db.speakerDao().updateProfile(profile.copy(name = name.trim()))
    }

    suspend fun deleteProfile(profile: VoiceProfile) = db.speakerDao().deleteProfile(profile)
}
