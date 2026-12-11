package com.nousfercorp.triferNoter.importer

import android.content.Context
import com.nousfercorp.triferNoter.NoterApp
import com.nousfercorp.triferNoter.data.db.RecordingStatus
import com.nousfercorp.triferNoter.refine.RefineService
import com.nousfercorp.triferNoter.speakers.SpeakerService
import kotlinx.coroutines.launch

/**
 * Notula 0.2.6: Batal dari UI. Kartu kemajuan langsung hilang dan status rekaman dipulihkan di aplikasi sendiri,
 * lalu layanan latar diminta berhenti. Dengan begitu Batal tetap berfungsi walau layanannya tidak menjawab
 * (mis. masih memuat model atau sudah dihentikan sistem).
 */
object Jobs {
    fun cancel(context: Context, id: Long, kind: JobKind) {
        ImportController.cancel(id)
        restore(context, id, kind)
        runCatching {
            when (kind) {
                JobKind.REFINE -> RefineService.cancel(context, id)
                JobKind.SPEAKERS -> SpeakerService.cancel(context, id)
                JobKind.TRANSCRIBE -> ImportService.cancel(context, id)
            }
        }
    }

    /** "Hentikan semua proses" di Pengaturan: semua kartu dibersihkan, status macet di basis data dipulihkan. */
    fun cancelAll(context: Context) {
        ImportController.cancelAll().forEach { (id, job) ->
            runCatching {
                when (job.kind) {
                    JobKind.REFINE -> RefineService.cancel(context, id)
                    JobKind.SPEAKERS -> SpeakerService.cancel(context, id)
                    JobKind.TRANSCRIBE -> ImportService.cancel(context, id)
                }
            }
        }
        val app = context.applicationContext as NoterApp
        app.container.appScope.launch {
            val dao = app.container.database.recordingDao()
            dao.getByStatus(RecordingStatus.MERAPIKAN.name).forEach {
                dao.update(it.copy(status = RecordingStatus.SELESAI.name))
            }
            dao.getByStatus(RecordingStatus.MENTRANSKRIP.name).forEach {
                dao.update(it.copy(status = RecordingStatus.TERHENTI.name))
            }
        }
    }

    private fun restore(context: Context, id: Long, kind: JobKind) {
        val app = context.applicationContext as NoterApp
        app.container.appScope.launch {
            val dao = app.container.database.recordingDao()
            val r = dao.getById(id) ?: return@launch
            when (kind) {
                JobKind.REFINE -> if (r.status == RecordingStatus.MERAPIKAN.name) {
                    dao.update(r.copy(status = RecordingStatus.SELESAI.name))
                }
                JobKind.SPEAKERS -> if (r.error != null) dao.update(r.copy(error = null))
                JobKind.TRANSCRIBE -> if (r.status == RecordingStatus.MENTRANSKRIP.name) {
                    dao.update(r.copy(status = RecordingStatus.TERHENTI.name))
                }
            }
        }
    }
}
