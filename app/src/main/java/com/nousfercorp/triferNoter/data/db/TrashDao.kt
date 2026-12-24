package com.nousfercorp.triferNoter.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Notula 0.3.4: Sampah. */
@Dao
interface TrashDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun put(t: Trashed)

    /** Keluarkan dari Sampah. */
    @Query("DELETE FROM trash WHERE recordingId = :id")
    suspend fun takeOut(id: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM trash WHERE recordingId = :id)")
    suspend fun contains(id: Long): Boolean

    @Query("SELECT recording.*, trash.deletedAt AS deletedAt FROM recording JOIN trash ON trash.recordingId = recording.id ORDER BY trash.deletedAt DESC")
    fun observe(): Flow<List<TrashedRecording>>

    @Query("SELECT recording.* FROM recording JOIN trash ON trash.recordingId = recording.id WHERE trash.deletedAt < :before")
    suspend fun olderThan(before: Long): List<Recording>
}
