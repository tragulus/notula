package com.nousfercorp.triferNoter.recording

import com.nousfercorp.triferNoter.audio.WavWriter
import com.nousfercorp.triferNoter.data.db.AppDatabase
import com.nousfercorp.triferNoter.data.db.RecordingStatus
import android.content.Context
import com.nousfercorp.triferNoter.importer.ImportController
import com.nousfercorp.triferNoter.importer.JobKind
import com.nousfercorp.triferNoter.importer.PendingJobs
import com.nousfercorp.triferNoter.util.ProcessLog
import java.io.File

/**
 * Dijalankan saat aplikasi mulai. Rekaman yang masih berstatus MEREKAM (atau impor MENTRANSKRIP) padahal tidak ada service aktif
 * berarti proses sempat dimatikan sistem. Header WAV diperbaiki dan statusnya menjadi TERHENTI.
 */
object RecordingRecovery {
    suspend fun run(context: Context, db: AppDatabase) {
        if (RecordingController.state.value.phase != Phase.IDLE) return
        val dao = db.recordingDao()
        // Notula 0.2.13: FINALISASI juga (proses dimatikan saat sisa transkrip sedang diselesaikan).
        val live = dao.getByStatus(RecordingStatus.MEREKAM.name) + dao.getByStatus(RecordingStatus.FINALISASI.name)
        val stale = live +
            if (ImportController.hasAny()) emptyList() else dao.getByStatus(RecordingStatus.MENTRANSKRIP.name)
        // Rapikan terputus: penggantian transkrip bersifat atomik, jadi transkrip lama masih utuh.
        if (!ImportController.hasAny()) {
            dao.getByStatus(RecordingStatus.MERAPIKAN.name).forEach {
                dao.update(it.copy(status = RecordingStatus.SELESAI.name))
            }
        }
        stale.forEach { rec ->
            val duration = rec.audioPath?.let { WavWriter.repair(File(it)) }
            // Notula 0.2.13: transkripsi rekaman yang terputus dilanjutkan dari segmen terakhir saat Notula dibuka.
            if (duration != null && duration > 0 && rec in live) {
                PendingJobs.add(context, rec.id, JobKind.TRANSCRIBE)
                ProcessLog.log("app", "rekaman id=${rec.id} terputus, transkripsinya akan dilanjutkan")
            }
            dao.update(
                rec.copy(
                    durationMs = duration ?: rec.durationMs,
                    status = if (duration != null && duration > 0) RecordingStatus.TERHENTI.name else RecordingStatus.GAGAL.name,
                ),
            )
        }
    }
}
