package id.tragulus.kerani.importer

import id.tragulus.kerani.util.ProcessLog
import id.tragulus.kerani.refine.RefineExtra
import id.tragulus.kerani.refine.PromptMode
import android.content.Context
import id.tragulus.kerani.KeraniApp
import id.tragulus.kerani.data.db.RecordingStatus
import id.tragulus.kerani.refine.RefineService
import id.tragulus.kerani.speakers.SpeakerService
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
        ProcessLog.log("app", "Batal $kind id=$id, kemajuan ${if (keepProgress) "disimpan" else "dibuang"}")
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
        val app = context.applicationContext as KeraniApp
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
            ProcessLog.log("app", "melanjutkan ${p.kind} id=${p.id} yang terputus")
            runCatching {
                when (p.kind) {
                    JobKind.REFINE -> RefineService.enqueue(
                        context, p.id,
                        RefineExtra.mode(p.extra)
                            ?.let { m -> runCatching { PromptMode.valueOf(m) }.getOrNull() },
                        RefineExtra.range(p.extra),
                        RefineExtra.engine(p.extra),
                    )
                    JobKind.SPEAKERS -> SpeakerService.enqueue(context, p.id)
                    JobKind.TRANSCRIBE -> ImportService.continueTranscript(context, p.id)
                }
            }
        }
    }

    private fun restore(context: Context, id: Long, kind: JobKind) {
        val app = context.applicationContext as KeraniApp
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
