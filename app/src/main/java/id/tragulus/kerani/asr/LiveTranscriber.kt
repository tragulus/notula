package id.tragulus.kerani.asr

import id.tragulus.kerani.glossary.Glossary
import id.tragulus.kerani.data.db.AppDatabase
import id.tragulus.kerani.data.db.Segment
import id.tragulus.kerani.recording.LiveStatus
import id.tragulus.kerani.recording.RecordingController
import id.tragulus.kerani.util.ProcessLog
import id.tragulus.kerani.util.WorkPower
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
    /**
     * Mode Otomatis: store kandidat deteksi (dari [TinyCatalog.autoCandidates])
     * + store tinylid. Bila keduanya tidak null, bahasa dipilih tinylid dari
     * ucapan pertama; [tinyStore] jadi cadangan bila deteksi ragu/gagal.
     */
    private val tinyAutoStores: List<TinyModelStore>? = null,
    private val tinyLidStore: TinyLidStore? = null,
    /** Model sherpa-onnx di [modelDir] sudah terpasang: dipakai bila model TinyASR belum ada dan tidak bisa diunduh. */
    private val sherpaInstalled: Boolean = false,
    /** Bahasa yang dipilih mode Otomatis, dipakai lagi bila transkripnya dilanjutkan. */
    private val onLanguage: (TinyLanguage) -> Unit = {},
) {
    private val lagWatch = LagWatch()

    /** Teks sempat tertinggal jauh, jadi kalimatnya mungkin menggumpal. */
    val fellBehind: Boolean get() = lagWatch.fellBehind

    /** Teksnya benar-benar ditulis TinyASR, bukan cadangan sherpa-onnx. */
    @Volatile
    var usedTiny = false
        private set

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

    /**
     * Unduh model TinyASR yang belum ada. Bila gagal (mis. HP offline), kembalikan mesin yang sudah terpasang: paket
     * TinyASR bahasa lain yang tersedia untuk mode Otomatis, lalu sherpa-onnx. Null = semua model siap.
     */
    private fun offlineEngine(): LiveEngine? {
        val auto = tinyAutoStores.takeIf { tinyLidStore != null }
        try {
            if (auto != null) {
                if (!tinyLidStore!!.isInstalled()) tinyLidStore.download()
                for (store in auto) if (!store.isInstalled()) store.download()
            } else if (tinyStore != null && !tinyStore.isInstalled()) tinyStore.download()
            return null
        } catch (t: Throwable) {
            val ready = if (auto != null) (listOfNotNull(tinyStore) + auto).firstOrNull { it.isInstalled() } else null
            val backup = when {
                ready != null -> {
                    onLanguage(ready.language)
                    usedTiny = true
                    TinyAsrEngine(ready).also { it.start() }.asLiveEngine()
                }
                sherpaInstalled -> StreamingAsr(modelDir).asLiveEngine()
                else -> throw t
            }
            ProcessLog.log("live", "id=$recordingId model tidak bisa diunduh (${t.message}), pakai ${if (ready != null) "TinyASR ${ready.language.id}" else "sherpa-onnx"}")
            return backup
        }
    }

    private suspend fun run() {
        RecordingController.update { it.copy(liveStatus = LiveStatus.LOADING) }
        val startedAt = SystemClock.elapsedRealtime()
        // Mode Otomatis: audio awal ditampung di sini selama deteksi bahasa,
        // lalu diumpankan utuh ke mesin terpilih (tidak ada yang hilang).
        val buffered = ArrayList<ShortArray>()
        val asr: LiveEngine = try {
            val offline = offlineEngine()
            if (offline != null) offline
            else if (tinyAutoStores != null && tinyLidStore != null) {
                // Unduhan on-demand: tinylid + paket kandidat yang belum ada,
                // baru diunduh sekarang karena mode Otomatis dipilih/dipakai (lihat offlineEngine).
                RecordingController.update { it.copy(liveStatus = LiveStatus.DETECTING, liveError = null) }
                val chosen = detectLanguage(buffered)
                val store = tinyAutoStores.firstOrNull { it.language == chosen } ?: tinyStore
                    ?: tinyAutoStores.first()
                if (!store.isInstalled()) store.download()
                onLanguage(store.language)
                usedTiny = true
                TinyAsrEngine(store).also { it.start() }.asLiveEngine()
            } else if (tinyStore != null) {
                usedTiny = true
                TinyAsrEngine(tinyStore).also { it.start() }.asLiveEngine()
            } else StreamingAsr(modelDir).asLiveEngine()
        } catch (t: Throwable) { // termasuk UnsatisfiedLinkError bila pustaka native gagal dimuat
            RecordingController.update {
                it.copy(liveStatus = LiveStatus.ERROR, liveError = t.message ?: t.javaClass.simpleName)
            }
            for (ignored in buffered) queuedSamples.addAndGet(-ignored.size.toLong())
            for (ignored in queue) queuedSamples.addAndGet(-ignored.size.toLong())
            return
        }
        RecordingController.update { it.copy(liveStatus = LiveStatus.ACTIVE, liveError = null) }
        ProcessLog.log("live", "id=$recordingId mesin siap setelah ${SystemClock.elapsedRealtime() - startedAt} ms, antrean ${pendingMs()} ms")

        try {
            var lastLagUpdate = 0L
            var firstTextLogged = false
            var lagging = false
            suspend fun process(chunk: ShortArray) {
                queuedSamples.addAndGet(-chunk.size.toLong())
                val events = asr.accept(chunk, chunk.size)
                if (!firstTextLogged && events.isNotEmpty()) {
                    firstTextLogged = true
                    ProcessLog.log("live", "id=$recordingId teks pertama setelah ${SystemClock.elapsedRealtime() - startedAt} ms, antrean ${pendingMs()} ms")
                }
                handle(events)

                lagWatch.update(pendingMs())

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
            // Audio yang ditampung selama deteksi bahasa diumpankan dulu, utuh.
            for (chunk in buffered) process(chunk)
            for (chunk in queue) process(chunk)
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

    /**
     * Mode Otomatis: tampung audio dari antrean ke [buffered] sambil menunggu
     * cukup ucapan, lalu tinylid memilih bahasa dari kandidat katalog.
     * Percobaan pertama sesudah 4 detik audio; bila belum ada ucapan atau
     * probabilitasnya di bawah ambang, dengarkan 2 detik lagi, sampai batas
     * 10 detik. Sesudah itu (atau bila tinylid gagal dimuat) pakai bahasa
     * cadangan [tinyStore] (manual terakhir). Model tinylid dilepas begitu
     * selesai. Rekaman tidak pernah menunggu: audio tetap masuk antrean dan
     * seluruh buffer diumpankan ke mesin sesudah bahasa terpilih.
     */
    private suspend fun detectLanguage(buffered: MutableList<ShortArray>): TinyLanguage {
        val fallback = tinyStore?.language ?: TinyLanguage.INDONESIA
        val lidStore = tinyLidStore ?: return fallback
        val vadPath = tinyAutoStores?.firstOrNull()?.let { File(it.dir, TinyModelStore.VAD).path }
            ?: return fallback
        val lid = try {
            TinyLidEngine(lidStore, vadPath)
        } catch (t: Throwable) {
            ProcessLog.log("live", "id=$recordingId tinylid gagal dimuat (${t.message}), pakai ${fallback.id}")
            return fallback
        }
        lid.use {
            var samples = 0
            var nextTry = DETECT_FIRST_SAMPLES
            var lastTried = 0
            while (true) {
                val chunk = queue.receiveCatching().getOrNull() ?: break
                buffered += chunk
                samples += chunk.size
                if (samples < nextTry) continue
                lastTried = samples
                val hit = lid.detect(concat(buffered, samples), samples, TinyCatalog.autoCandidateIds)
                ProcessLog.log(
                    "live",
                    "id=$recordingId tinylid ${samples * 1000 / StreamingAsr.SAMPLE_RATE} ms -> " +
                        (hit?.let { "${it.first} p=${"%.2f".format(it.second)}" } ?: "tidak ada ucapan"),
                )
                if (hit != null && hit.second >= DETECT_MIN_PROBABILITY) {
                    return TinyLanguage.fromId(hit.first)
                }
                if (samples >= DETECT_MAX_SAMPLES) break
                nextTry = samples + DETECT_STEP_SAMPLES
            }
            // Rekaman dihentikan sebelum batas deteksi: coba sekali pada sisa buffer.
            if (samples >= StreamingAsr.SAMPLE_RATE && samples > lastTried) {
                val hit = lid.detect(concat(buffered, samples), samples, TinyCatalog.autoCandidateIds)
                if (hit != null && hit.second >= DETECT_MIN_PROBABILITY) {
                    ProcessLog.log("live", "id=$recordingId tinylid akhir -> ${hit.first} p=${"%.2f".format(hit.second)}")
                    return TinyLanguage.fromId(hit.first)
                }
            }
        }
        ProcessLog.log("live", "id=$recordingId tinylid ragu/tidak ada ucapan, pakai cadangan ${fallback.id}")
        return fallback
    }

    private fun concat(chunks: List<ShortArray>, total: Int): ShortArray {
        val out = ShortArray(total)
        var pos = 0
        for (c in chunks) {
            c.copyInto(out, pos)
            pos += c.size
        }
        return out
    }

    private var glossary: Glossary? = null

    private companion object {
        const val LAG_LOG_MS = 3_000L
        const val LAG_CLEAR_MS = 500L
        const val MIN_FINISH_MS = 120_000L
        const val MAX_FINISH_MS = 45 * 60_000L
        // Deteksi bahasa mode Otomatis: coba pada 4 detik audio pertama,
        // tambah 2 detik tiap percobaan ragu, berhenti pada 10 detik.
        const val DETECT_FIRST_SAMPLES = 4 * StreamingAsr.SAMPLE_RATE
        const val DETECT_STEP_SAMPLES = 2 * StreamingAsr.SAMPLE_RATE
        const val DETECT_MAX_SAMPLES = 10 * StreamingAsr.SAMPLE_RATE
        // Ambang yakin tinylid: probabilitas bahasa terpilih di antara kandidat.
        // Di bawah ini dianggap ragu (ucapan mungkin bukan kandidat mana pun,
        // atau terlalu pendek/berisik) dan bahasa cadangan yang dipakai.
        // 0,60 dipilih supaya pilihan yang nyaris imbang tidak mengunci bahasa
        // yang salah sepanjang rekaman; nilai p tiap deteksi dicatat ke log
        // untuk dievaluasi dari uji HP.
        const val DETECT_MIN_PROBABILITY = 0.60f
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
                        Segment(recordingId = recordingId, startMs = e.startMs, endMs = e.endMs, text = text, doubts = e.doubts, wordTimes = e.wordTimes),
                    )
                    RecordingController.addLiveLine(text)
                }
            }
        }
    }
}
