package com.nousfercorp.triferNoter.speakers

import android.content.Context
import android.os.Process
import com.nousfercorp.triferNoter.NoterApp
import com.nousfercorp.triferNoter.importer.Checkpoints
import com.nousfercorp.triferNoter.importer.JobKind
import com.nousfercorp.triferNoter.importer.PendingJobs
import com.nousfercorp.triferNoter.util.ProcessLog
import com.nousfercorp.triferNoter.util.WorkPower
import kotlinx.coroutines.CompletableDeferred
import java.io.File
import kotlin.concurrent.thread

/**
 * Kenali pembicara sambil transkripsi berjalan: membuntuti WAV yang masih ditulis, satu jendela 3 menit setiap kali
 * sudah lengkap. Hasilnya ditulis sebagai titik simpan biasa, jadi SpeakerService tinggal meneruskan sisanya dan
 * menempelkan nama setelah transkrip selesai. Gagal di sini tidak mengganggu transkripsi.
 *
 * Memakai dua utas berprioritas biasa supaya transkripsi tetap didahulukan, dan berhenti sementara selama merekam.
 */
class SpeakerFollower(context: Context, private val id: Long, private val wav: File, totalSamples: Long) {
    private val app = context.applicationContext
    private val shift = SpeakerLabeler.shiftFor(totalSamples)
    private val done = CompletableDeferred<Unit>()

    @Volatile
    private var stopping = false

    init {
        thread(name = "notula-ikuti-suara-$id", isDaemon = true) {
            runCatching { follow() }.onFailure { ProcessLog.log("pembicara", "id=$id pengikut berhenti: ${it.message}") }
            done.complete(Unit)
        }
    }

    /** Jendela yang sedang dihitung diselesaikan dulu; panggil [join] sebelum menjalankan SpeakerService. */
    fun stop() {
        stopping = true
    }

    suspend fun join() = done.await()

    private fun follow() {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
        val store = (app as NoterApp).container.speakerModels
        val saved = SpeakerCheckpoint.load(app, id, wav)
        var state = saved?.state
        val useShift = saved?.shift ?: shift
        var labeler: SpeakerLabeler? = null
        var windows = 0
        try {
            while (!stopping) {
                if (WorkPower.recordingActive || !SpeakerLabeler.windowReady(wav, state)) {
                    Thread.sleep(500)
                    continue
                }
                val l = labeler ?: SpeakerLabeler(store.segmentationFile, store.embeddingFile, THREADS, useShift).also { labeler = it }
                state = l.advance(wav, state)
                SpeakerCheckpoint.save(app, id, wav, useShift, state)
                windows++
            }
        } finally {
            labeler?.release()
            ProcessLog.log("pembicara", "id=$id dikenali sambil transkripsi: $windows jendela")
        }
    }

    companion object {
        private const val THREADS = 2

        /** Null bila model pembicara belum diunduh: transkripsi berjalan seperti biasa. */
        fun start(context: Context, id: Long, wav: File, totalSamples: Long): SpeakerFollower? {
            val app = context.applicationContext as NoterApp
            return if (app.container.speakerModels.isInstalled()) SpeakerFollower(context, id, wav, totalSamples) else null
        }

        /** Selesaikan dan tempelkan nama; dipanggil setelah transkrip jadi. Tanpa model tidak berbuat apa-apa. */
        fun finishLabels(context: Context, id: Long) {
            val app = context.applicationContext as NoterApp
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
