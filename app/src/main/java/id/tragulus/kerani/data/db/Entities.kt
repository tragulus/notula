package id.tragulus.kerani.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

/** Status siklus hidup sebuah rekaman (lihat PRD §7). */
enum class RecordingStatus {
    MEREKAM,
    /** Berkas audio yang diimpor sedang ditranskripsi. */
    MENTRANSKRIP,
    FINALISASI,
    SELESAI,
    MERAPIKAN,
    TERHENTI,
    GAGAL,
}

@Entity(tableName = "recording")
data class Recording(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long,
    val durationMs: Long = 0,
    val status: String = RecordingStatus.MEREKAM.name,
    val audioPath: String? = null,
    val language: String = "id",
    val error: String? = null,
)

@Entity(
    tableName = "chunk",
    foreignKeys = [
        ForeignKey(
            entity = Recording::class,
            parentColumns = ["id"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["recordingId", "chunkIndex"], unique = true)],
)
data class Chunk(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val chunkIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val filePath: String,
    /** BELUM, SELESAI, atau GAGAL. */
    val sttState: String = "BELUM",
)

@Entity(
    tableName = "segment",
    foreignKeys = [
        ForeignKey(
            entity = Recording::class,
            parentColumns = ["id"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("recordingId")],
)
data class Segment(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    val recordingId: Long,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val edited: Boolean = false,
    /** Notula: indeks pembicara hasil diarisasi (0, 1, ...), null bila belum dikenali. */
    val speaker: Int? = null,
    /** Kata yang mesin kurang yakin; lihat Doubts. Tidak ikut sinkron. */
    @ColumnInfo(defaultValue = "") val doubts: String = "",
    /** Saat mulai tiap kata; lihat WordTimes. Kosong bila mesinnya tidak memberi waktu per kata. Tidak ikut sinkron. */
    @ColumnInfo(defaultValue = "") val wordTimes: String = "",
)

/** Indeks pencarian teks penuh untuk [Segment.text]. */
@Fts4(contentEntity = Segment::class)
@Entity(tableName = "segment_fts")
data class SegmentFts(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val text: String,
)

@Entity(
    tableName = "bookmark",
    foreignKeys = [
        ForeignKey(
            entity = Recording::class,
            parentColumns = ["id"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("recordingId")],
)
data class Bookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val timeMs: Long,
    val label: String = "",
)

// ------------------------------------------------------------------------------------------- Notula 0.2.0

/** Kamus istilah: [term] ditulis benar, [variants] satu salah dengar per baris. */
@Entity(tableName = "term")
data class Term(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val term: String,
    val variants: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/** Catatan rapat per rekaman (tab Catatan). */
@Entity(
    tableName = "meeting_note",
    foreignKeys = [
        ForeignKey(
            entity = Recording::class,
            parentColumns = ["id"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class MeetingNote(
    @PrimaryKey val recordingId: Long,
    val place: String = "",
    val participants: String = "",
    val discussion: String = "",
    val decisions: String = "",
    val openIssues: String = "",
)

/** Tindak lanjut rapat: tugas, penanggung jawab, tenggat. */
@Entity(
    tableName = "action_item",
    foreignKeys = [
        ForeignKey(
            entity = Recording::class,
            parentColumns = ["id"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("recordingId")],
)
data class ActionItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val task: String,
    val owner: String = "",
    val due: String = "",
    val position: Int = 0,
)

/** Mode lapangan: foto, lokasi, atau catatan singkat yang menempel pada menit rekaman. */
@Entity(
    tableName = "field_note",
    foreignKeys = [
        ForeignKey(
            entity = Recording::class,
            parentColumns = ["id"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("recordingId")],
)
data class FieldNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val timeMs: Long,
    /** FOTO, LOKASI, atau CATATAN. */
    val kind: String,
    val text: String = "",
    val photoPath: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

enum class FieldKind { FOTO, LOKASI, CATATAN }

/** Nama pembicara per rekaman, beserta sidik suaranya (embedding) untuk disimpan sebagai profil. */
@Entity(
    tableName = "speaker_name",
    primaryKeys = ["recordingId", "speaker"],
    foreignKeys = [
        ForeignKey(
            entity = Recording::class,
            parentColumns = ["id"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SpeakerName(
    val recordingId: Long,
    val speaker: Int,
    val name: String,
    val embedding: ByteArray? = null,
)

/** Profil suara yang disimpan di perangkat untuk menamai pembicara otomatis. */
@Entity(tableName = "voice_profile")
data class VoiceProfile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val embedding: ByteArray,
    val samples: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Notula 0.3.4: rekaman di Sampah. Tabel tersendiri (bukan kolom di [Recording]) supaya layanan latar yang menulis ulang
 * baris rekaman tidak bisa mengeluarkannya dari Sampah tanpa sengaja.
 */
@Entity(
    tableName = "trash",
    foreignKeys = [
        ForeignKey(
            entity = Recording::class,
            parentColumns = ["id"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class Trashed(
    @PrimaryKey val recordingId: Long,
    val deletedAt: Long,
)

/** Rekaman di Sampah beserta waktu dihapusnya. */
data class TrashedRecording(
    @Embedded val recording: Recording,
    val deletedAt: Long,
)

/** Hasil pencarian lintas rekaman. */
data class SearchHit(
    val segmentId: Long,
    val recordingId: Long,
    val startMs: Long,
    val text: String,
    val title: String,
    val createdAt: Long,
)
