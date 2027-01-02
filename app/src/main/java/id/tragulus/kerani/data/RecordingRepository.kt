package id.tragulus.kerani.data

import id.tragulus.kerani.asr.LiveReplay
import androidx.room.withTransaction
import id.tragulus.kerani.data.db.AppDatabase
import id.tragulus.kerani.data.db.Bookmark
import id.tragulus.kerani.data.db.Recording
import id.tragulus.kerani.data.db.Segment
import id.tragulus.kerani.data.db.Trashed
import id.tragulus.kerani.data.db.TrashedRecording
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * [onTrashed] dipanggil setelah sebuah rekaman masuk Sampah, untuk menghentikan proses yang masih berjalan.
 * [onDeleted] dipanggil setelah dihapus permanen, untuk membuang titik simpannya (memuat sidik suara).
 */
class RecordingRepository(
    private val db: AppDatabase,
    private val onDeleted: (Long) -> Unit = {},
    private val onTrashed: (Long) -> Unit = {},
) {
    fun observeAll(): Flow<List<Recording>> = db.recordingDao().observeAll()

    fun observe(id: Long): Flow<Recording?> = db.recordingDao().observeById(id)

    fun observeSegments(id: Long): Flow<List<Segment>> = db.segmentDao().observeByRecording(id)

    fun observeBookmarks(id: Long): Flow<List<Bookmark>> = db.bookmarkDao().observeByRecording(id)

    /**
     * Ganti transkrip otomatis dengan hasil baru (mis. Rapikan) dalam satu transaksi. Segmen yang sudah diedit
     * pengguna dipertahankan, dan segmen baru yang tumpang tindih dengannya dibuang.
     */
    suspend fun replaceTranscript(recordingId: Long, fresh: List<Segment>) = db.withTransaction {
        val dao = db.segmentDao()
        val edited = dao.getAll(recordingId).filter { it.edited }
        dao.deleteAuto(recordingId)
        dao.insertAll(fresh.filter { f -> edited.none { e -> f.startMs < e.endMs && f.endMs > e.startMs } })
    }

    /**
     * Notula 0.2.14: Rapikan sebagian. Hanya segmen otomatis yang titik tengahnya di [fromMs, toMs) diganti; segmen
     * di luar bagian itu dan segmen yang diedit pengguna tetap.
     */
    suspend fun replaceTranscriptRange(recordingId: Long, fromMs: Long, toMs: Long, fresh: List<Segment>) = db.withTransaction {
        val dao = db.segmentDao()
        val all = dao.getAll(recordingId)
        val edited = all.filter { it.edited }
        val drop = all.filter { !it.edited && (it.startMs + it.endMs) / 2 in fromMs until toMs }
        drop.map { it.id }.chunked(500).forEach { dao.deleteIds(it) }
        dao.insertAll(fresh.filter { f -> edited.none { e -> f.startMs < e.endMs && f.endMs > e.startMs } })
    }

    /** Buang salinan transkrip rekaman langsung yang tersimpan dobel (lihat LiveReplay). Mengembalikan jumlahnya. */
    suspend fun removeLiveReplays(): Int = db.withTransaction {
        val dao = db.segmentDao()
        val extra = dao.getAllRecordings().groupBy { it.recordingId }.values
            .flatMap { LiveReplay.find(it) }
        extra.map { it.id }.chunked(500).forEach { dao.deleteIds(it) }
        extra.size
    }

    suspend fun setDoubts(segmentId: Long, doubts: String) = db.segmentDao().setDoubts(segmentId, doubts)

    suspend fun editSegment(segmentId: Long, text: String) {
        val clean = text.trim()
        if (clean.isNotEmpty()) db.segmentDao().updateText(segmentId, clean)
    }

    /**
     * Simpan suntingan satu paragraf (beberapa segmen [parts]): teksnya masuk ke segmen pertama yang rentang waktunya
     * diperluas, segmen lainnya dihapus. Tidak berbuat apa-apa bila transkrip sudah berganti sejak dialog dibuka.
     */
    suspend fun editParagraph(parts: List<Segment>, text: String) = db.withTransaction {
        val clean = text.trim()
        if (clean.isEmpty() || parts.isEmpty()) return@withTransaction
        val dao = db.segmentDao()
        val now = dao.getAll(parts[0].recordingId).associateBy { it.id }
        val live = parts.map { now[it.id]?.takeIf { n -> n.text == it.text } ?: return@withTransaction }
        dao.update(live[0].copy(text = clean, endMs = live.maxOf { it.endMs }, edited = true))
        dao.deleteIds(live.drop(1).map { it.id })
    }

    // ---------------------------------------------------------------- Sampah (0.3.4)
    fun observeTrash(): Flow<List<TrashedRecording>> = db.trashDao().observe()

    /** Pindahkan ke Sampah; dihapus permanen setelah [TrashRules.KEEP_DAYS] hari. */
    suspend fun trash(id: Long) {
        db.trashDao().put(Trashed(id, System.currentTimeMillis()))
        onTrashed(id)
    }

    suspend fun restore(id: Long) = db.trashDao().takeOut(id)

    /** Hapus permanen yang sudah lewat batas waktu. */
    suspend fun purgeTrash(now: Long = System.currentTimeMillis()): Int {
        val old = db.trashDao().olderThan(TrashRules.purgeBefore(now))
        old.forEach { deleteForever(it) }
        return old.size
    }

    /** Hapus permanen: baris database (segmen, penanda, chunk ikut terhapus lewat CASCADE) dan berkas audio. */
    suspend fun deleteForever(recording: Recording) = withContext(Dispatchers.IO) {
        recording.audioPath?.let { runCatching { File(it).delete() } }
        // Notula: foto mode lapangan ikut dihapus.
        db.fieldNoteDao().getAll(recording.id).forEach { n -> n.photoPath?.let { runCatching { File(it).delete() } } }
        db.recordingDao().delete(recording)
        onDeleted(recording.id)
    }
}
