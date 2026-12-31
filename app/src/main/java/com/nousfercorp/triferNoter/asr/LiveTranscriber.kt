package com.nousfercorp.triferNoter.asr

import com.nousfercorp.triferNoter.glossary.Glossary
import com.nousfercorp.triferNoter.data.db.AppDatabase
import com.nousfercorp.triferNoter.data.db.Segment
import com.nousfercorp.triferNoter.recording.LiveStatus
import com.nousfercorp.triferNoter.recording.RecordingController
import com.nousfercorp.triferNoter.util.ProcessLog
import com.nousfercorp.triferNoter.util.WorkPower
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * Menjalankan [StreamingAsr] di luar thread perekaman. Audio masuk lewat antrean tak terbatas sehingga
 * perekaman TIDAK PERNAH menunggu mesin (PRD §8.2). Jika mesin tertinggal, antrean dikejar kemudian.
 */
class LiveTranscriber(
    private val modelDir: File,
    private val recordingId: Long,
    private val db: AppDatabase,
    private val scope: CoroutineScope,
    /** Suhu, layar, dan mode daya HP saat ini, untuk log. */
    private val phoneState: () -> String = { "" },
    /** Prototipe TinyASR: bila tidak null, mesin live memakai TinyASR dari store ini. */
    private val tinyStore: TinyModelStore? = null,
) {
    private val queue = Channel<ShortArray>(Channel.UNLIMITED)
    private val queuedSamples = AtomicLong(0)
    private var job: Job? = null

    fun start() {
        // Notula 0.3.5: utas sendiri berprioritas tinggi, supaya teks live tidak kalah dari pekerjaan lain di HP.
        val dispatcher = WorkPower.heavyDispatcher("notula-live")
        job = scope.launch(dispatcher) { run() }.also { j -> j.invokeOnCompletion { dispatcher.close() } }
    }

    /** Dipanggil dari thread perekaman. Menyalin buffer dan segera kembali. */
    fun feed(buffer: ShortArray, n: Int) {
        queuedSamples.addAndGet(n.toLong())
        queue.trySend(buffer.copyOf(n))
    }

    /** Audio (ms) yang masih menunggu di antrean. */
    fun pendingMs(): Long = queuedSamples.get() * 1000L / StreamingAsr.SAMPLE_RATE

    /**
     * Tutup antrean, tunggu sisa diproses. Audio yang tersisa tetap aman di berkas WAV.
     *
     * Notula 0.2.7: saat layar terkunci HP sering memperlambat prosesor, jadi antrean bisa tertinggal jauh.
     * Batas tunggu kini mengikuti panjang antrean (bukan 2 menit tetap) supaya bagian yang direkam saat layar
     * terkunci tidak terbuang ketika rekaman dihentikan.
     */
    suspend fun finish(timeoutMs: Long = finishTimeoutMs()): Boolean {
        queue.close()
        val done = withTimeoutOrNull(timeoutMs) { job?.join() }
        if (done == null) job?.cancel()
        // Notula 0.2.13: false = transkrip belum mencakup seluruh audio (batas tunggu habis atau mesin gagal);
        // sisanya dilanjutkan dari berkas WAV oleh ImportService.
        return done != null && completed
    }

    @Volatile
    private var completed = false

    private fun finishTimeoutMs(): Long =
        (MIN_FINISH_MS + pendingMs() * 2).coerceAtMost(MAX_FINISH_MS)

    private suspend fun run() {
        RecordingController.update { it.copy(liveStatus = LiveStatus.LOADING) }
        val startedAt = SystemClock.elapsedRealtime()
        val asr: LiveEngine = try {
            if (tinyStore != null) {
                if (!tinyStore.isInstalled()) tinyStore.download()
                TinyAsrEngine(tinyStore.dir).also { it.start() }.asLiveEngine()
            } else StreamingAsr(modelDir).asLiveEngine()
        } catch (t: Throwable) { // termasuk UnsatisfiedLinkError bila pustaka native gagal dimuat
            RecordingController.update {
                it.copy(liveStatus = LiveStatus.ERROR, liveError = t.message ?: t.javaClass.simpleName)
            }
            for (ignored in queue) queuedSamples.addAndGet(-ignored.size.toLong())
            return
        }
        RecordingController.update { it.copy(liveStatus = LiveStatus.ACTIVE, liveError = null) }
        ProcessLog.log("live", "id=$recordingId mesin siap setelah ${SystemClock.elapsedRealtime() - startedAt} ms, antrean ${pendingMs()} ms")

        try {
            var lastLagUpdate = 0L
            var firstTextLogged = false
            var lagging = false
            for (chunk in queue) {
                queuedSamples.addAndGet(-chunk.size.toLong())
                val events = asr.accept(chunk, chunk.size)
                if (!firstTextLogged && events.isNotEmpty()) {
                    firstTextLogged = true
                    ProcessLog.log("live", "id=$recordingId teks pertama setelah ${SystemClock.elapsedRealtime() - startedAt} ms, antrean ${pendingMs()} ms")
                }
                handle(events)

                val now = System.nanoTime() / 1_000_000
                if (now - lastLagUpdate >= 500) {
                    lastLagUpdate = now
                    val lag = queuedSamples.get() * 1000L / StreamingAsr.SAMPLE_RATE
                    RecordingController.update { it.copy(liveLagMs = lag) }
                    // Notula 0.3.5: catat saat teks tertinggal, beserta suhu dan mode daya HP, untuk mencari sebabnya.
                    if (!lagging && lag > LAG_LOG_MS || lagging && lag < LAG_CLEAR_MS) {
                        lagging = !lagging
                        ProcessLog.log("live", "id=$recordingId ${if (lagging) "tertinggal" else "terkejar"}, antrean $lag ms; ${phoneState()}")
                    }
                }
            }
            handle(asr.finish())
            completed = true
        } catch (t: Throwable) {
            RecordingController.update {
                it.copy(liveStatus = LiveStatus.ERROR, liveError = t.message ?: t.javaClass.simpleName)
            }
        } finally {
            asr.close()
            RecordingController.update { it.copy(liveLagMs = 0, livePartial = "") }
        }
    }

    private var glossary: Glossary? = null

    private companion object {
        const val LAG_LOG_MS = 3_000L
        const val LAG_CLEAR_MS = 500L
        const val MIN_FINISH_MS = 120_000L
        const val MAX_FINISH_MS = 45 * 60_000L
    }

    private suspend fun handle(events: List<AsrEvent>) {
        for (e in events) {
            when (e) {
                is AsrEvent.Partial -> RecordingController.update { it.copy(livePartial = e.text) }
                is AsrEvent.Final -> {
                    // Notula: kamus istilah dimuat sekali per rekaman.
                    val g = glossary ?: Glossary.load(db).also { glossary = it }
                    val text = g.apply(e.text)
                    db.segmentDao().insert(
                        Segment(recordingId = recordingId, startMs = e.startMs, endMs = e.endMs, text = text),
                    )
                    RecordingController.addLiveLine(text)
                }
            }
        }
    }
}
