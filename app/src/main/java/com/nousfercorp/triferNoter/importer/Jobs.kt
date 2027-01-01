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
    /**
     * Notula 0.2.13: [keepProgress] = simpan kemajuan (menjalankan proses yang sama lagi melanjutkan dari situ).
     * Hanya pilihan "buang kemajuan" milik pengguna yang menghapus titik simpan.
     */
    fun cancel(context: Context, id: Long, kind: JobKind, keepProgress: Boolean = true) {
        ImportController.cancel(id)
        if (keepProgress) {
            PendingJobs.remove(context, id, kind)
        } else {
            PendingJobs.requestDiscard(context, id, kind)
            PendingJobs.discard(context, id, kind)
        }
        com.nousfercorp.triferNoter.util.ProcessLog.log("app", "Batal $kind id=$id, kemajuan ${if (keepProgress) "disimpan" else "dibuang"}")
        restore(context, id, kind)
        runCatching {
            when (kind) {
                JobKind.REFINE -> RefineService.cancel(context, id)
                JobKind.SPEAKERS -> SpeakerService.cancel(context, id)
                JobKind.TRANSCRIBE -> ImportService.cancel(context, id)
            }
        }
    }

    /** Notula 0.3.4: rekaman masuk Sampah; hentikan prosesnya, kemajuan disimpan. */
    fun cancelFor(context: Context, id: Long) {
        val running = ImportController.progress.value[id]?.kind
        for (kind in JobKind.entries) if (kind == running || PendingJobs.contains(context, id, kind)) cancel(context, id, kind)
    }

    /** "Hentikan semua proses" di Pengaturan: semua kartu dibersihkan, status macet di basis data dipulihkan. */
    fun cancelAll(context: Context) {
        PendingJobs.clearAll(context)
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

    /**
     * Notula 0.2.11: dipanggil saat aplikasi dibuka. Rapikan/Kenali pembicara yang terputus karena aplikasi dimatikan
     * sistem dijalankan lagi dan melanjutkan dari titik simpan.
     */
    fun resumePending(context: Context) {
        for (p in PendingJobs.all(context)) {
            if (ImportController.isActive(p.id)) continue
            com.nousfercorp.triferNoter.util.ProcessLog.log("app", "melanjutkan ${p.kind} id=${p.id} yang terputus")
            runCatching {
                when (p.kind) {
                    JobKind.REFINE -> RefineService.enqueue(
                        context, p.id,
                        com.nousfercorp.triferNoter.refine.RefineExtra.mode(p.extra)
                            ?.let { m -> runCatching { com.nousfercorp.triferNoter.refine.PromptMode.valueOf(m) }.getOrNull() },
                        com.nousfercorp.triferNoter.refine.RefineExtra.range(p.extra),
                        com.nousfercorp.triferNoter.refine.RefineExtra.engine(p.extra),
                    )
                    JobKind.SPEAKERS -> SpeakerService.enqueue(context, p.id)
                    JobKind.TRANSCRIBE -> ImportService.continueTranscript(context, p.id)
                }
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
