package id.tragulus.kerani.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordingDao {
    @Query("SELECT id FROM recording")
    suspend fun allIds(): List<Long>

    /** Tanpa yang ada di Sampah (0.3.4), begitu juga [observeById]. */
    @Query("SELECT * FROM recording WHERE id NOT IN (SELECT recordingId FROM trash) ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Recording>>

    @Query("SELECT * FROM recording WHERE id = :id")
    suspend fun getById(id: Long): Recording?

    @Query("SELECT * FROM recording WHERE id = :id AND id NOT IN (SELECT recordingId FROM trash)")
    fun observeById(id: Long): Flow<Recording?>

    @Query("SELECT * FROM recording WHERE status = :status")
    suspend fun getByStatus(status: String): List<Recording>

    @Insert
    suspend fun insert(recording: Recording): Long

    @Update
    suspend fun update(recording: Recording)

    @Delete
    suspend fun delete(recording: Recording)
}

@Dao
interface ChunkDao {
    @Insert
    suspend fun insert(chunk: Chunk): Long

    @Query("SELECT * FROM chunk WHERE recordingId = :recordingId ORDER BY chunkIndex")
    suspend fun getByRecording(recordingId: Long): List<Chunk>

    @Query("SELECT * FROM chunk WHERE recordingId = :recordingId AND sttState = 'BELUM' ORDER BY chunkIndex")
    suspend fun getPending(recordingId: Long): List<Chunk>

    @Query("UPDATE chunk SET sttState = :state WHERE id = :id")
    suspend fun setSttState(id: Long, state: String)
}

@Dao
interface SegmentDao {
    @Insert
    suspend fun insert(segment: Segment): Long

    @Update
    suspend fun update(segment: Segment)

    @Insert
    suspend fun insertAll(segments: List<Segment>)

    @Query("SELECT * FROM segment WHERE recordingId = :recordingId ORDER BY startMs")
    suspend fun getAll(recordingId: Long): List<Segment>

    /** Simpan hasil edit pengguna. Segmen yang diedit dipertahankan saat transkrip diganti (mis. Rapikan). */
    @Query("UPDATE segment SET text = :text, edited = 1 WHERE id = :id")
    suspend fun updateText(id: Long, text: String)

    /** Notula 0.2.14: hapus segmen tertentu (Rapikan sebagian). */
    @Query("DELETE FROM segment WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>)

    /** Hapus transkrip otomatis; segmen yang sudah diedit pengguna dipertahankan. */
    @Query("DELETE FROM segment WHERE recordingId = :recordingId AND edited = 0")
    suspend fun deleteAuto(recordingId: Long)

    @Query("SELECT * FROM segment WHERE recordingId = :recordingId ORDER BY startMs")
    fun observeByRecording(recordingId: Long): Flow<List<Segment>>

    /** Cari kata di seluruh transkrip lewat indeks FTS. */
    @Query(
        """
        SELECT segment.* FROM segment
        JOIN segment_fts ON segment.id = segment_fts.rowid
        WHERE segment_fts MATCH :query
        ORDER BY segment.recordingId DESC, segment.startMs
        """,
    )
    fun search(query: String): Flow<List<Segment>>

    /** Notula: pencarian lintas rekaman beserta judulnya. */
    @Query(
        """
        SELECT segment.id AS segmentId, segment.recordingId AS recordingId, segment.startMs AS startMs,
            segment.text AS text, recording.title AS title, recording.createdAt AS createdAt
        FROM segment
        JOIN segment_fts ON segment.id = segment_fts.rowid
        JOIN recording ON recording.id = segment.recordingId
        WHERE segment_fts MATCH :query AND recording.id NOT IN (SELECT recordingId FROM trash)
        ORDER BY recording.createdAt DESC, segment.startMs
        LIMIT 500
        """,
    )
    suspend fun searchHits(query: String): List<SearchHit>

    /** Ganti teks tanpa menandai segmen sebagai suntingan pengguna (mis. koreksi kamus). */
    @Query("UPDATE segment SET text = :text WHERE id = :id")
    suspend fun setTextQuiet(id: Long, text: String)

    @Query("UPDATE segment SET doubts = :doubts WHERE id = :id")
    suspend fun setDoubts(id: Long, doubts: String)

    @Query("SELECT * FROM segment ORDER BY recordingId, startMs")
    suspend fun getAllRecordings(): List<Segment>

    @Query("UPDATE segment SET speaker = :speaker WHERE id = :id")
    suspend fun setSpeaker(id: Long, speaker: Int?)

    @Query("UPDATE segment SET speaker = :into WHERE recordingId = :recordingId AND speaker IN (:from)")
    suspend fun moveSpeakers(recordingId: Long, from: List<Int>, into: Int)
}

@Dao
interface TermDao {
    @Query("SELECT * FROM term ORDER BY term COLLATE NOCASE")
    fun observeAll(): Flow<List<Term>>

    @Query("SELECT * FROM term")
    suspend fun getAll(): List<Term>

    @Query("SELECT * FROM term WHERE term = :term COLLATE NOCASE LIMIT 1")
    suspend fun findByTerm(term: String): Term?

    @Insert
    suspend fun insert(term: Term): Long

    @Update
    suspend fun update(term: Term)

    @Delete
    suspend fun delete(term: Term)
}

@Dao
interface MeetingNoteDao {
    @Query("SELECT * FROM meeting_note WHERE recordingId = :recordingId")
    fun observe(recordingId: Long): Flow<MeetingNote?>

    @Query("SELECT * FROM meeting_note WHERE recordingId = :recordingId")
    suspend fun get(recordingId: Long): MeetingNote?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: MeetingNote)

    @Query("SELECT * FROM action_item WHERE recordingId = :recordingId ORDER BY position, id")
    fun observeActions(recordingId: Long): Flow<List<ActionItem>>

    @Query("SELECT * FROM action_item WHERE recordingId = :recordingId ORDER BY position, id")
    suspend fun getActions(recordingId: Long): List<ActionItem>

    @Query("DELETE FROM action_item WHERE recordingId = :recordingId")
    suspend fun clearActions(recordingId: Long)

    @Insert
    suspend fun insertActions(items: List<ActionItem>)
}

@Dao
interface FieldNoteDao {
    @Query("SELECT * FROM field_note WHERE recordingId = :recordingId ORDER BY timeMs")
    fun observe(recordingId: Long): Flow<List<FieldNote>>

    @Query("SELECT * FROM field_note WHERE recordingId = :recordingId ORDER BY timeMs")
    suspend fun getAll(recordingId: Long): List<FieldNote>

    @Insert
    suspend fun insert(note: FieldNote): Long

    @Delete
    suspend fun delete(note: FieldNote)
}

@Dao
interface SpeakerDao {
    @Query("SELECT * FROM speaker_name WHERE recordingId = :recordingId ORDER BY speaker")
    fun observeNames(recordingId: Long): Flow<List<SpeakerName>>

    @Query("SELECT * FROM speaker_name WHERE recordingId = :recordingId ORDER BY speaker")
    suspend fun getNames(recordingId: Long): List<SpeakerName>

    @Query("SELECT * FROM speaker_name WHERE recordingId = :recordingId AND speaker = :speaker")
    suspend fun getName(recordingId: Long, speaker: Int): SpeakerName?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertName(name: SpeakerName)

    @Query("DELETE FROM speaker_name WHERE recordingId = :recordingId")
    suspend fun clearNames(recordingId: Long)

    @Query("DELETE FROM speaker_name WHERE recordingId = :recordingId AND speaker IN (:speakers)")
    suspend fun deleteNames(recordingId: Long, speakers: List<Int>)

    @Query("SELECT * FROM voice_profile ORDER BY name COLLATE NOCASE")
    fun observeProfiles(): Flow<List<VoiceProfile>>

    @Query("SELECT * FROM voice_profile")
    suspend fun getProfiles(): List<VoiceProfile>

    @Query("SELECT * FROM voice_profile WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findProfile(name: String): VoiceProfile?

    @Insert
    suspend fun insertProfile(profile: VoiceProfile): Long

    @Update
    suspend fun updateProfile(profile: VoiceProfile)

    @Delete
    suspend fun deleteProfile(profile: VoiceProfile)
}

@Dao
interface BookmarkDao {
    @Insert
    suspend fun insert(bookmark: Bookmark): Long

    @Query("SELECT * FROM bookmark WHERE recordingId = :recordingId ORDER BY timeMs")
    fun observeByRecording(recordingId: Long): Flow<List<Bookmark>>

    @Delete
    suspend fun delete(bookmark: Bookmark)
}
