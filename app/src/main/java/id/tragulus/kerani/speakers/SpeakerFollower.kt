package id.tragulus.kerani.speakers

import android.content.Context
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import id.tragulus.kerani.KeraniApp
import id.tragulus.kerani.importer.Checkpoints
import id.tragulus.kerani.importer.JobKind
import id.tragulus.kerani.importer.PendingJobs
import id.tragulus.kerani.util.ProcessLog
import id.tragulus.kerani.util.WorkPower
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * Boleh tidaknya pembicara dikenali saat rekaman langsung berjalan. Teks langsung selalu didahulukan: berhenti begitu
 * teks tertinggal [PAUSE_LAG_MS], dan baru lanjut setelah benar-benar terkejar supaya tidak hidup-mati terus.
 */
class LivePace {
    private var held = false

    fun mayRun(lagMs: Long, hot: Boolean): Boolean {
        held = hot || lagMs >= PAUSE_LAG_MS || held && lagMs > RESUME_LAG_MS
        return !held
    }

    companion object {
        const val PAUSE_LAG_MS = 3_000L
        const val RESUME_LAG_MS = 1_000L
    }
}

/**
 * Kenali pembicara sambil transkripsi berjalan: membuntuti WAV yang masih ditulis, satu jendela 3 menit setiap kali
 * sudah lengkap. Hasilnya ditulis sebagai titik simpan biasa, jadi SpeakerService tinggal meneruskan sisanya dan
 * menempelkan nama setelah transkrip selesai. Gagal di sini tidak mengganggu transkripsi.
 *
 * Impor: dua utas berprioritas biasa, berhenti sementara selama merekam. Rekaman langsung ([liveLagMs] diisi): satu
 * utas, dan mengalah menurut [LivePace], juga di tengah jendela.
 */
class SpeakerFollower private constructor(
    context: Context,
    private val id: Long,
    private val wav: File,
    private val liveLagMs: (() -> Long)?,
) {
    private val app = context.applicationContext
    private val done = CompletableDeferred<Unit>()

    @Volatile
    private var stopping = false

    private val pace = LivePace()

    private fun launch(previous: SpeakerFollower?) {
        thread(name = "notula-ikuti-suara-$id", isDaemon = true) {
            runCatching {
                // Satu rekaman hanya boleh punya satu penulis titik simpan.
                previous?.let { runBlocking { it.join() } }
                follow()
            }.onFailure { ProcessLog.log("pembicara", "id=$id pengikut berhenti: ${it.message}") }
            active.remove(id, this)
            done.complete(Unit)
        }
    }

    /** Jendela yang sedang dihitung diselesaikan dulu; panggil [join] sebelum menjalankan SpeakerService. */
    fun stop() {
        stopping = true
    }

    suspend fun join() = done.await()

    private fun mayRun(): Boolean {
        val lag = liveLagMs ?: return !WorkPower.recordingActive
        val hot = app.getSystemService(PowerManager::class.java).currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        return pace.mayRun(lag(), hot)
    }

    private fun follow() {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
        val store = (app as KeraniApp).container.speakerModels
        val saved = SpeakerCheckpoint.load(app, id, wav)
        var state = saved?.state
        val useShift = saved?.shift ?: SpeakerLabeler.WINDOW_SHIFT_RATIO
        var labeler: SpeakerLabeler? = null
        var windows = 0
        var heldMs = 0L
        var busyMs = 0L
        try {
            while (!stopping) {
                if (!SpeakerLabeler.windowReady(wav, state) || !mayRun()) {
                    Thread.sleep(500)
                    continue
                }
                val l = labeler ?: SpeakerLabeler(store.segmentationFile, store.embeddingFile, if (liveLagMs != null) 1 else THREADS, useShift).also { labeler = it }
                val t0 = SystemClock.elapsedRealtime()
                state = l.advance(wav, state) {
                    while (liveLagMs != null && !stopping && !mayRun()) {
                        Thread.sleep(200)
                        heldMs += 200
                    }
                }
                SpeakerCheckpoint.save(app, id, wav, useShift, state)
                windows++
                busyMs += SystemClock.elapsedRealtime() - t0
            }
        } finally {
            labeler?.release()
            ProcessLog.log("pembicara", "id=$id dikenali sambil ${if (liveLagMs != null) "merekam" else "transkripsi"}: $windows jendela dalam ${busyMs / 1000} dtk, mengalah ${heldMs / 1000} dtk")
        }
    }

    companion object {
        private const val THREADS = 2
        private val active = ConcurrentHashMap<Long, SpeakerFollower>()

        /** Null bila model pembicara belum diunduh: transkripsi berjalan seperti biasa. */
        fun start(context: Context, id: Long, wav: File, liveLagMs: (() -> Long)? = null): SpeakerFollower? {
            val app = context.applicationContext as KeraniApp
            if (!app.container.speakerModels.isInstalled()) return null
            val f = SpeakerFollower(context, id, wav, liveLagMs)
            val previous = active.put(id, f)
            previous?.stop()
            f.launch(previous)
            return f
        }

        /** Hentikan pengikut rekaman ini (bila ada) dan tunggu titik simpan terakhirnya tertulis. */
        suspend fun stopAndWait(id: Long) {
            val f = active[id] ?: return
            f.stop()
            f.join()
        }

        /** Selesaikan dan tempelkan nama; dipanggil setelah transkrip jadi. Tanpa model tidak berbuat apa-apa. */
        fun finishLabels(context: Context, id: Long) {
            val app = context.applicationContext as KeraniApp
            if (!app.container.speakerModels.isInstalled()) return
            // Bila layanan tidak boleh dimulai dari latar, tugasnya tetap tercatat dan dilanjutkan saat Kerani dibuka.
            runCatching { SpeakerService.enqueue(context, id) }
                .onFailure { ProcessLog.log("pembicara", "id=$id ditunda sampai aplikasi dibuka: ${it.message}") }
        }
    }
}

/** Titik simpan Kenali pembicara, dipakai SpeakerService dan [SpeakerFollower]. */
object SpeakerCheckpoint {
    fun save(context: Context, id: Long, audio: File, shift: Float, st: LabelerState) {
        runCatching {
            PendingJobs.writeCheckpoint(
                context, id, JobKind.SPEAKERS, Checkpoints.encodeSpeakers(Checkpoints.Speakers(audio.length(), shift, st)),
            )
        }
    }

    /** WAV hanya pernah bertambah panjang, jadi titik simpan dari berkas yang lebih pendek tetap berlaku. */
    fun load(context: Context, id: Long, audio: File): Checkpoints.Speakers? {
        val c = PendingJobs.readCheckpoint(context, id, JobKind.SPEAKERS)?.let(Checkpoints::decodeSpeakers) ?: return null
        if (!c.fits(audio.length())) {
            ProcessLog.log("pembicara", "id=$id titik simpan tidak cocok dengan audio, mulai dari awal")
            return null
        }
        return c
    }
}
