package com.nousfercorp.triferNoter.data.db

import androidx.room.Dao
import androidx.room.Query

/** Notula 0.3.0: kosongkan isi satu rekaman sebelum diganti versi dari komputer (sinkron Wi-Fi). */
@Dao
interface SyncDao {
    @Query("DELETE FROM segment WHERE recordingId = :id")
    suspend fun clearSegments(id: Long)

    @Query("DELETE FROM speaker_name WHERE recordingId = :id")
    suspend fun clearSpeakerNames(id: Long)

    @Query("DELETE FROM action_item WHERE recordingId = :id")
    suspend fun clearActions(id: Long)

    /** Foto tetap; hanya catatan teks dan lokasi yang ikut sinkron. */
    @Query("DELETE FROM field_note WHERE recordingId = :id AND kind != 'FOTO'")
    suspend fun clearFieldNotes(id: Long)

    /** Rekaman aktif; yang di Sampah dianggap terhapus oleh sinkron. */
    @Query("SELECT * FROM recording WHERE id NOT IN (SELECT recordingId FROM trash) ORDER BY createdAt DESC")
    suspend fun allRecordings(): List<Recording>

    /** Semua id, termasuk yang di Sampah. */
    @Query("SELECT id FROM recording")
    suspend fun allIds(): List<Long>
}
