package id.tragulus.kerani.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import id.tragulus.kerani.util.ProcessLog

@Database(
    entities = [
        Recording::class,
        Chunk::class,
        Segment::class,
        SegmentFts::class,
        Bookmark::class,
        Term::class,
        MeetingNote::class,
        ActionItem::class,
        FieldNote::class,
        SpeakerName::class,
        VoiceProfile::class,
        Trashed::class,
    ],
    version = 5,
    exportSchema = true,
    // Notula 0.2.0: kamus, catatan rapat, tindak lanjut, mode lapangan, pembicara, profil suara.
    // Notula 0.3.4: Sampah.
    // 4: kata meragukan per segmen. 5: waktu per kata.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recordingDao(): RecordingDao
    abstract fun chunkDao(): ChunkDao
    abstract fun segmentDao(): SegmentDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun termDao(): TermDao
    abstract fun meetingNoteDao(): MeetingNoteDao
    abstract fun fieldNoteDao(): FieldNoteDao
    abstract fun speakerDao(): SpeakerDao
    abstract fun syncDao(): SyncDao
    abstract fun trashDao(): TrashDao

    companion object {
        fun build(context: Context): AppDatabase {
            val dir = checkNotNull(context.getDatabasePath(DatabaseRename.NEW_NAME).parentFile)
            val name = DatabaseRename.migrate(dir, log = { ProcessLog.log("app", it) })
            return Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        }
    }
}
