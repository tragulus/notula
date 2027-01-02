package id.tragulus.kerani.refine

import id.tragulus.kerani.data.db.Recording
import id.tragulus.kerani.asr.WhisperModelStore
import id.tragulus.kerani.asr.LiveModel
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import android.os.SystemClock
import id.tragulus.kerani.glossary.Glossary
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import id.tragulus.kerani.MainActivity
import id.tragulus.kerani.KeraniApp
import id.tragulus.kerani.R
import id.tragulus.kerani.asr.ChunkPlanner
import id.tragulus.kerani.asr.ChunkRange
import id.tragulus.kerani.asr.HallucinationFilter
import id.tragulus.kerani.asr.TinyAsrEngine
import id.tragulus.kerani.asr.TinyCatalog
import id.tragulus.kerani.asr.TinyLanguage
import id.tragulus.kerani.asr.TinyLidEngine
import id.tragulus.kerani.asr.TinyModelStore
import id.tragulus.kerani.asr.WhisperEngine
import id.tragulus.kerani.asr.WhisperSupport
import id.tragulus.kerani.data.db.RecordingStatus
import id.tragulus.kerani.data.db.Segment
import id.tragulus.kerani.importer.ImportController
import id.tragulus.kerani.importer.JobKind
import id.tragulus.kerani.importer.PendingJobs
import id.tragulus.kerani.util.WorkPower
import id.tragulus.kerani.speakers.SpeakerFollower
import id.tragulus.kerani.util.ProcessLog
import id.tragulus.kerani.importer.Checkpoints
import id.tragulus.kerani.importer.JobEnd
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fitur "Rapikan": memproses ulang audio tersimpan dengan Whisper medium (lebih akurat, bertanda baca) dan
 * mengganti transkrip live. Audio dipotong di jeda ([ChunkPlanner]) karena Whisper kehilangan teks bila diberi
 * aliran panjang. Berjalan sebagai foreground service (dataSync), beberapa catatan diproses berurutan.
 */
class RefineService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Channel<Long>(Channel.UNLIMITED)
    private val pending = AtomicInteger(0)
    private val cancelled = ConcurrentHashMap.newKeySet<Long>()
    private val promptModes = ConcurrentHashMap<Long, PromptMode>()
    /** Notula 0.2.14: bagian rekaman yang dirapikan (tidak ada = seluruh rekaman). */
    private val ranges = ConcurrentHashMap<Long, RefineRange>()
    /** Mesin Rapikan saat diantrekan ("tinyasr"/"medium"/"turbo"); kosong = ikuti Pengaturan. */
    private val engines = ConcurrentHashMap<Long, String>()
    private val queued = ConcurrentHashMap.newKeySet<Long>()
    private var workerStarted = false
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile private var engine: WhisperEngine? = null
    @Volatile private var fullWindow = false
    @Volatile private var tuner: ThreadTuner? = null
    @Volatile private var meter: SpeedMeter? = null

    /** Notula 0.2.8: Whisper dijalankan di satu utas khusus berprioritas tinggi (tetap cepat saat di latar). */
    private val whisperDispatcher = WorkPower.heavyDispatcher("notula-whisper")

    private val container get() = (application as KeraniApp).container
    private val db get() = container.database

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REFINE -> {
                val id = intent.getLongExtra(EXTRA_ID, 0L)
                intent.getStringExtra(EXTRA_PROMPT_MODE)?.let { m ->
                    runCatching { PromptMode.valueOf(m) }.getOrNull()?.let { promptModes[id] = it }
                }
                intent.getStringExtra(EXTRA_ENGINE)?.let { engines[id] = it }
                val from = intent.getLongExtra(EXTRA_FROM_MS, -1L)
                val to = intent.getLongExtra(EXTRA_TO_MS, -1L)
                if (from >= 0 && to > from) ranges[id] = RefineRange(from, to) else ranges.remove(id)
                createChannel()
                // Notula 0.2.11: startForeground selalu dipanggil dulu (wajib setelah startForegroundService).
                val started = runCatching {
                    ServiceCompat.startForeground(
                        this, NOTIF_ID, buildNotification(getString(R.string.refine_notif_preparing), -1, 0L),
                        WorkPower.processingServiceType(),
                    )
                }.isSuccess
                // Dimulai ulang sistem untuk proses yang sudah selesai/dibatalkan, duplikat, atau tidak boleh tampil
                // di latar depan: abaikan. Proses yang tertunda tetap tercatat dan dilanjutkan saat aplikasi dibuka.
                val stale = (flags and START_FLAG_REDELIVERY) != 0 && !PendingJobs.contains(this, id, JobKind.REFINE)
                val dup = id in queued
                ProcessLog.log(
                    "rapikan",
                    "onStartCommand id=$id ulang=${(flags and START_FLAG_REDELIVERY) != 0} fg=$started basi=$stale " +
                        "ganda=$dup; ${ProcessLog.briefState(this)}",
                )
                if (id <= 0 || !started || stale || !queued.add(id)) {
                    if (pending.get() == 0) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                    return START_NOT_STICKY
                }
                pending.incrementAndGet()
                acquireWakeLock()
                val saved = PendingJobs.savedFraction(this, id, JobKind.REFINE)
                if (saved > 0f) ProcessLog.log("rapikan", "id=$id ada titik simpan ${(saved * 100).toInt()}%")
                ImportController.begin(id, JobKind.REFINE, saved)
                queue.trySend(id)
                startWorker()
                return START_REDELIVER_INTENT
            }
            ACTION_CANCEL -> {
                val id = intent.getLongExtra(EXTRA_ID, 0L)
                cancelled.add(id)
                ProcessLog.log("rapikan", "Batal id=$id")
                engine?.abort() // hentikan potongan yang sedang diproses
            }
            else -> if (pending.get() == 0) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startWorker() {
        if (workerStarted) return
        workerStarted = true
        scope.launch {
            for (id in queue) {
                try {
                    process(id)
                } finally {
                    queued.remove(id)
                    if (pending.decrementAndGet() <= 0) {
                        releaseWakeLock()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- proses satu catatan

    private suspend fun process(id: Long) {
        val dao = db.recordingDao()
        val rec = dao.getById(id) ?: run { ImportController.clear(id); return }
        val prevStatus = rec.status
        val ctx = currentCoroutineContext()
        var error: String? = null
        var abortedByUser = false
        var replaced = false
        var keepForResume = false
        var heldHeavy = false
        var sourceId: String? = null

        // Notula 0.2.6: penjaga. Batal dari UI (tanpa menunggu intent) dan proses yang tidak maju selama
        // STALL_TIMEOUT_MS menghentikan whisper lewat abort, lalu memberi pesan yang jelas.
        val lastProgressAt = AtomicLong(SystemClock.uptimeMillis())
        val stalled = AtomicBoolean(false)
        // Notula 0.3.5: true = potongan yang sedang berjalan dihentikan karena pengguna mulai merekam; diulang nanti.
        yielded = false
        val sleepWatch = ProcessLog.SleepWatch("rapikan")
        ProcessLog.log("rapikan", "proses id=$id mulai, utas maks=${WorkPower.heavyThreads}; ${WorkPower.cpuSummary()}")
        val watchdog = scope.launch {
            while (isActive) {
                delay(1_000)
                sleepWatch.tick()
                if (ImportController.isCancelled(id)) cancelled.add(id)
                // Notula 0.2.12: diukur dengan jam aktif CPU. Sebelumnya jam nyata dipakai, sehingga bila CPU tidur
                // saat layar mati, proses langsung dianggap macet dan dihentikan begitu layar dinyalakan lagi.
                if (SystemClock.uptimeMillis() - lastProgressAt.get() > STALL_TIMEOUT_MS) {
                    if (!stalled.get()) ProcessLog.log("rapikan", "id=$id tidak maju ${STALL_TIMEOUT_MS / 60_000} menit, dihentikan")
                    stalled.set(true)
                    cancelled.add(id)
                }
                if (id in cancelled) {
                    engine?.abort()
                    break
                }
                if (WorkPower.recordingActive) synchronized(yieldLock) {
                    engine?.let {
                        it.abort()
                        yielded = true
                    }
                }
            }
        }
        try {
            // Notula 0.2.11: tunggu giliran bila Kenali pembicara sedang berjalan.
            heldHeavy = WorkPower.acquireHeavy(
                onWaiting = {
                    ImportController.set(id, 0f, JobKind.REFINE)
                    notify(buildNotification(getString(R.string.job_waiting_other), -1, id))
                },
                cancelled = {
                    lastProgressAt.set(SystemClock.uptimeMillis()) // menunggu giliran bukan macet
                    id in cancelled || ImportController.isCancelled(id)
                },
            )
            if (!heldHeavy) throw CancellationException("dibatalkan saat menunggu")
            lastProgressAt.set(SystemClock.uptimeMillis())
            yieldToRecording(id, lastProgressAt)
            val audio = rec.audioPath?.let(::File)?.takeIf { it.exists() }
                ?: error(getString(R.string.refine_error_no_audio))
            // Mesin dipilih saat diantrekan; resume memakai mesin yang sama walau Pengaturan berubah.
            val modelId = engines[id] ?: container.settings.refineModel.value
            sourceId = modelId
            if (modelId == ENGINE_TINYASR) {
                dao.update(rec.copy(status = RecordingStatus.MERAPIKAN.name, error = null))
                ImportController.set(id, 0f, JobKind.REFINE)
                val outcome = runTinyRefine(id, rec, audio, lastProgressAt)
                replaced = outcome.replaced
                abortedByUser = outcome.aborted
                error = outcome.error
                return
            }
            check(WhisperSupport.isSupported) { getString(R.string.refine_error_unsupported) }
            val store = container.whisperFor(modelId)
            check(store.isInstalled()) { getString(R.string.refine_error_no_model) }

            dao.update(rec.copy(status = RecordingStatus.MERAPIKAN.name, error = null))
            ImportController.set(id, 0f, JobKind.REFINE)

            val frameDb = withContext(Dispatchers.IO) { ChunkPlanner.frameDbFromWav(audio) }
            val mask = ChunkPlanner.speechMask(frameDb)
            val range = ranges[id]
            val allChunks = ChunkPlanner.plan(frameDb, maxChunkSec = MAX_CHUNK_SEC)
            // Notula 0.2.14: Rapikan sebagian = hanya potongan yang bersinggungan dengan bagian yang dipilih.
            val chunks = if (range == null) allChunks else allChunks.filter {
                range.overlaps(ChunkPlanner.framesToSamples(it.startFrame) * 1000L / 16_000, ChunkPlanner.framesToSamples(it.endFrame) * 1000L / 16_000)
            }
            if (chunks.isEmpty()) error(getString(R.string.refine_error_empty))
            val replaceFromMs = ChunkPlanner.framesToSamples(chunks.first().startFrame) * 1000L / 16_000
            val replaceToMs = ChunkPlanner.framesToSamples(chunks.last().endFrame) * 1000L / 16_000
            val totalAudioMs = chunks.sumOf { (ChunkPlanner.framesToSamples(it.endFrame) - ChunkPlanner.framesToSamples(it.startFrame)) * 1000L / 16_000 }
            val loadStart = SystemClock.elapsedRealtime()
            // Notula 0.3.5: beri tempat untuk model Rapikan (±0,8 GB).
            LiveModel.release("Rapikan")
            val rebuilt = if (store.needsFastBuild()) rebuildModel(store, id, modelId, lastProgressAt) else false
            if (id in cancelled) throw CancellationException("dibatalkan saat model dibuat ulang")
            var whisper = withContext(Dispatchers.IO) {
                try {
                    WhisperEngine(store.runFile.path, WorkPower.heavyThreads)
                } catch (e: IllegalStateException) {
                    if (!rebuilt) throw e
                    ProcessLog.log("rapikan", "id=$id model hasil buat ulang tidak bisa dimuat, kembali ke unduhan asli")
                    store.dropFast()
                    WhisperEngine(store.runFile.path, WorkPower.heavyThreads)
                }
            }
            store.dropDownloadAfterFast()
            fullWindow = store.variant.fullWindow
            ProcessLog.log(
                "rapikan",
                "id=$id model=$modelId (${store.runFile.name}, ${store.runFile.length() / 1_000_000} MB) dimuat " +
                    "${SystemClock.elapsedRealtime() - loadStart} ms; audio ${totalAudioMs / 60_000} menit" +
                    (range?.let { " (bagian ${it.fromMs / 60_000}–${it.toMs / 60_000} menit)" } ?: ""),
            )
            tuner = ThreadTuner(WorkPower.heavyThreads)
            meter = SpeedMeter()
            engine = whisper
            lastProgressAt.set(SystemClock.uptimeMillis())
            // Batal yang datang selama model dimuat: abort di-reset saat memuat, jadi diulang di sini.
            if (id in cancelled) whisper.abort()

            val mode = promptModes[id] ?: DEFAULT_PROMPT_MODE
            val live = if (mode == PromptMode.NONE) emptyList() else {
                db.segmentDao().getAll(id).map { LiveSeg(it.startMs, it.endMs, it.text) }
            }
            // Transkrip live selalu dimuat sebagai pembanding: frasa penutup seperti "Terima kasih" hanya lolos bila
            // mesin live juga mendengarnya. Lihat SegmentGate.
            val liveSpans = db.segmentDao().getAll(id).map { LiveSpan(it.startMs, it.endMs, it.text) }
            Log.i(TAG, "mode petunjuk=$mode, segmen live=${liveSpans.size}")

            val fresh = ArrayList<Segment>()
            language = whisperLanguage(audio, whisper, chunks, mask, id, lastProgressAt)
            val ckptKey = RefineLanguage.checkpointKey(RefineExtra.encode(null, range), language)
            // Notula 0.2.11: lanjutkan dari titik simpan bila proses sebelumnya terputus.
            val startChunk = loadCheckpoint(id, chunks.size, fresh, ckptKey)
            if (startChunk > 0) {
                Log.i(TAG, "lanjut dari potongan $startChunk/${chunks.size}, ${fresh.size} segmen tersimpan")
                ImportController.set(id, startChunk.toFloat() / chunks.size, JobKind.REFINE)
            }
            var lastNotify = 0L
            val wall = SpeedMeter()
            var lastSave = SystemClock.elapsedRealtime()
            var lastLog = SystemClock.elapsedRealtime()
            ProcessLog.log("rapikan", "id=$id ${chunks.size} potongan, mulai dari ${startChunk}, mode=$mode, bahasa=$language")
            RandomAccessFile(audio, "r").use { raf ->
                for ((i, c) in chunks.withIndex()) {
                    if (i < startChunk) continue
                    if (!ctx.isActive || id in cancelled) {
                        abortedByUser = true
                        break
                    }
                    val startSample = ChunkPlanner.framesToSamples(c.startFrame)
                    val n = ChunkPlanner.framesToSamples(c.endFrame) - startSample

                    // Whisper kadang melewatkan kalimat (awal, tengah, atau akhir) pada jendela berisi beberapa
                    // kalimat. Setelah satu potongan diproses, cari suara yang belum punya segmen (dari energi
                    // audio) dan proses ulang celahnya sebagai potongan kecil.
                    val keep = fresh.size
                    var chunkT0 = SystemClock.elapsedRealtime()
                    do {
                        while (fresh.size > keep) fresh.removeAt(fresh.lastIndex)
                        if (WorkPower.recordingActive) {
                            withContext(Dispatchers.IO) {
                                saveCheckpoint(id, chunks.size, i, fresh, ckptKey)
                                // Model Rapikan (±0,9 GB) ikut dilepas: log HP nyata mencatat memori kritis saat model
                                // live dan Rapikan sama-sama dimuat. Memuatnya lagi hanya beberapa detik.
                                synchronized(yieldLock) { engine = null }
                                whisper.close()
                            }
                            yieldToRecording(id, lastProgressAt)
                            if (id in cancelled || ImportController.isCancelled(id)) {
                                cancelled.add(id)
                                break
                            }
                            whisper = withContext(Dispatchers.IO) { WhisperEngine(store.runFile.path, WorkPower.heavyThreads) }
                            synchronized(yieldLock) {
                                yielded = false
                                engine = whisper
                            }
                            lastProgressAt.set(SystemClock.uptimeMillis())
                            ProcessLog.log("rapikan", "id=$id dilanjutkan setelah merekam, potongan ${i + 1}/${chunks.size}")
                        } else synchronized(yieldLock) {
                            if (yielded) {
                                yielded = false
                                whisper.clearAbort()
                            }
                        }
                        if (id in cancelled) break
                        val covered = ArrayList<LongRange>()
                        val chunkMs = startSample * 1000L / 16_000
                        val prompt = RefinePrompt.build(live, chunkMs, chunkMs + n * 1000L / 16_000, mode)
                        // Notula 0.2.8: potongan yang praktis senyap dilewati (Whisper hanya berhalusinasi di sana).
                        val hasSpeech = ChunkPlanner.countSpeechFrames(mask, c.startFrame, c.endFrame) >= MIN_SPEECH_FRAMES
                        chunkT0 = SystemClock.elapsedRealtime()
                        if (hasSpeech) runRange(raf, whisper, id, mask, startSample, startSample + n, covered, fresh, "chunk ${i + 1}/${chunks.size}", prompt, liveSpans)
                        lastProgressAt.set(SystemClock.uptimeMillis())
                        val tried = HashSet<Pair<Int, Int>>()
                        for (pass in 1..(if (hasSpeech) MAX_GAP_PASSES else 0)) {
                            if (id in cancelled || yielded) break
                            val gaps = ChunkPlanner.findGaps(mask, c.startFrame, c.endFrame, covered)
                                .filter { tried.add(it.startFrame to it.endFrame) }
                            if (gaps.isEmpty()) break
                            for (g in gaps) {
                                if (id in cancelled || yielded) break
                                val gs = ChunkPlanner.framesToSamples(g.startFrame)
                                val ge = ChunkPlanner.framesToSamples(g.endFrame)
                                val gMs = gs * 1000L / 16_000
                                val gPrompt = RefinePrompt.build(live, gMs, ge * 1000L / 16_000, mode)
                                runRange(raf, whisper, id, mask, gs, ge, covered, fresh, "celah ${g.startFrame * 0.02f}s", gPrompt, liveSpans)
                                lastProgressAt.set(SystemClock.uptimeMillis())
                            }
                        }
                    } while (yielded)
                    if (id in cancelled) abortedByUser = true
                    if (abortedByUser) break
                    // Kecepatan per audio unik (termasuk pengisian celah) untuk perkiraan sisa waktu.
                    wall.add(n * 1000L / 16_000, SystemClock.elapsedRealtime() - chunkT0)
                    val p = (i + 1).toFloat() / chunks.size
                    ImportController.set(id, p, JobKind.REFINE)
                    if (SystemClock.elapsedRealtime() - lastLog >= PROGRESS_LOG_MS) {
                        lastLog = SystemClock.elapsedRealtime()
                        val m = meter
                        val doneAudio = chunks.take(i + 1).drop(startChunk).sumOf {
                            (ChunkPlanner.framesToSamples(it.endFrame) - ChunkPlanner.framesToSamples(it.startFrame)) * 1000L / 16_000
                        }
                        val eta = wall.etaMs((totalAudioMs * (1 - p)).toLong())
                        ProcessLog.log(
                            "rapikan",
                            "id=$id ${i + 1}/${chunks.size} (${(p * 100).toInt()}%); utas=${tuner?.next()} " +
                                "RTF whisper=${ThreadTuner.fmt(m?.rtf ?: 0.0)} total=${ThreadTuner.fmt(wall.rtf)} " +
                                "panggilan=${m?.calls} audio=${doneAudio / 1000}s " +
                                "sisa≈${eta?.let { "${it / 60_000} menit" } ?: "?"}; ${ProcessLog.briefState(this)}",
                        )
                    }
                    if (SystemClock.elapsedRealtime() - lastSave >= CHECKPOINT_EVERY_MS) {
                        lastSave = SystemClock.elapsedRealtime()
                        withContext(Dispatchers.IO) { saveCheckpoint(id, chunks.size, i + 1, fresh, ckptKey) }
                    }
                    val now = System.nanoTime() / 1_000_000
                    if (now - lastNotify >= 1_000) {
                        lastNotify = now
                        notify(buildNotification(rec.title, (p * 100).toInt(), id))
                    }
                }
            }

            if (!abortedByUser) {
                // Notula: kamus istilah juga berlaku untuk hasil Rapikan.
                val glossary = Glossary.load(db)
                if (!glossary.isEmpty) {
                    for (i in fresh.indices) fresh[i] = fresh[i].copy(text = glossary.apply(fresh[i].text))
                }
                if (fresh.isEmpty()) {
                    error = getString(R.string.refine_error_empty) // jangan hapus transkrip lama
                } else if (range != null) {
                    container.recordings.replaceTranscriptRange(id, replaceFromMs, replaceToMs, fresh)
                    replaced = true
                } else {
                    container.recordings.replaceTranscript(id, fresh)
                    replaced = true
                }
                meter?.let { m ->
                    ProcessLog.log("rapikan", "id=$id kecepatan akhir RTF whisper=${ThreadTuner.fmt(m.rtf)} total=${ThreadTuner.fmt(wall.rtf)} (${wall.procMs / 60_000} menit untuk ${wall.audioMs / 60_000} menit audio, ${m.calls} panggilan), utas=${tuner?.chosen}")
                    if (wall.audioMs >= 5 * 60_000L) RefineSpeed.save(this@RefineService, modelId, wall.rtf)
                }
            }
        } catch (e: CancellationException) {
            abortedByUser = true
            // Dihentikan sistem (bukan Batal): simpan untuk dilanjutkan.
            keepForResume = !(id in cancelled || ImportController.isCancelled(id))
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        } finally {
            watchdog.cancel()
            ProcessLog.log(
                "rapikan",
                "proses id=$id selesai: berhasil=$replaced batal=$abortedByUser lanjutNanti=$keepForResume " +
                    "macet=${stalled.get()} galat=${error ?: "-"}",
            )
            if (heldHeavy) WorkPower.releaseHeavy()
            // Notula 0.2.13: titik simpan hanya dihapus bila berhasil atau pengguna memilih buang kemajuan. Penjaga
            // macet, galat, dan Batal biasa menyimpannya; menjalankan Rapikan lagi melanjutkan dari situ.
            val userCancelled = (id in cancelled || ImportController.isCancelled(id)) && !stalled.get()
            val end = JobEnd.of(
                success = replaced,
                userCancelled = userCancelled,
                discardRequested = PendingJobs.takeDiscardRequest(this@RefineService, id, JobKind.REFINE),
                failed = error != null || stalled.get(),
            )
            when {
                !end.keepCheckpoint -> PendingJobs.discard(this@RefineService, id, JobKind.REFINE)
                !end.autoResume -> PendingJobs.remove(this@RefineService, id, JobKind.REFINE)
            }
            ProcessLog.log("rapikan", "id=$id berakhir: $end, titik simpan ${if (end.keepCheckpoint) "disimpan" else "dihapus"}")
            if (stalled.get()) error = getString(R.string.refine_error_stalled, STALL_TIMEOUT_MS / 60_000)
            withContext(NonCancellable + Dispatchers.IO) {
                engine?.let { runCatching { it.close() } }
                engine = null
                dao.getById(id)?.let { r ->
                    // Berhasil: SELESAI. Dibatalkan/gagal: kembali ke status semula, transkrip lama tetap utuh.
                    val status = if (replaced) RecordingStatus.SELESAI.name else prevStatus
                    dao.update(r.copy(status = status, error = if (replaced) null else error))
                }
                if (replaced && sourceId != null) {
                    // Penanda sumber transkrip: hasil cepat TinyASR bisa dibedakan dari Whisper di Detail.
                    getSharedPreferences(SOURCE_PREFS, MODE_PRIVATE).edit()
                        .putString(id.toString(), sourceId).apply()
                }
                cancelled.remove(id)
                engines.remove(id)
                ImportController.clear(id)
                // Segmen baru belum berlabel: tempelkan pembicaranya. Perapian TinyASR otomatis sesudah merekam berjalan
                // sebelum pelabelan pertama, jadi pelabelan tetap dijalankan walau perapiannya gagal atau dibatalkan.
                val labeled = db.speakerDao().getNames(id).isNotEmpty()
                val firstLabels = !labeled && sourceId == ENGINE_TINYASR && !end.autoResume
                if (replaced && labeled || firstLabels) SpeakerFollower.finishLabels(this@RefineService, id)
            }
        }
    }

    private data class TinyOutcome(val replaced: Boolean, val aborted: Boolean, val error: String?)

    /**
     * Rapikan cepat TinyASR: file pass full-context atas WAV tersimpan, diumpankan per 5 detik
     * supaya rekaman panjang tidak dimuat utuh ke RAM. Segmen tersimpan bertahap lewat titik
     * simpan yang sama dengan Whisper (satuan detik audio, kunci khusus TinyASR); resume
     * mengumpankan ulang dari akhir segmen terakhir. Hasilnya hasil cepat: boleh ditimpa
     * Rapikan Whisper sesudahnya, dan penanda sumbernya dicatat pemanggil.
     */
    private suspend fun runTinyRefine(
        id: Long,
        rec: Recording,
        audio: File,
        lastProgressAt: AtomicLong,
    ): TinyOutcome {
        val range = ranges[id]
        val totalSamples = ((audio.length() - 44) / 2).coerceAtLeast(0)
        val audioMs = totalSamples * 1000L / 16_000
        val fromMs = (range?.fromMs ?: 0L).coerceIn(0, audioMs)
        val toMs = (range?.toMs ?: audioMs).coerceIn(fromMs, audioMs)
        if (toMs - fromMs < 1_000) return TinyOutcome(false, false, getString(R.string.refine_error_empty))
        val totalSec = ((toMs - fromMs) / 1000).toInt().coerceAtLeast(1)
        val key = TinyRefinePlan.checkpointKey(ENGINE_TINYASR, range)
        val fresh = ArrayList<Segment>()
        loadCheckpoint(id, totalSec, fresh, key)
        val resumeFromMs = TinyRefinePlan.resumeFromMs(fresh.map { it.endMs }, fromMs)
        if (resumeFromMs > fromMs) {
            ProcessLog.log("rapikan", "id=$id TinyASR melanjutkan dari ${resumeFromMs / 1000}s, ${fresh.size} segmen tersimpan")
            ImportController.set(id, ((resumeFromMs - fromMs).toFloat() / (toMs - fromMs)).coerceIn(0f, 1f), JobKind.REFINE)
        }

        // Bahasa mengikuti pilihan TinyASR di Pengaturan; model diunduh saat
        // dipakai bila belum ada (on-demand), dengan pemberitahuan yang jelas.
        val selection = container.settings.tinyLanguage.value
        val language = try {
            withContext(Dispatchers.IO) {
                val needsDownload = if (TinyCatalog.isAuto(selection)) {
                    !container.tinyLidStore.isInstalled() ||
                        TinyCatalog.autoCandidates.any { !container.tinyModelStore(it).isInstalled() }
                } else {
                    !container.tinyModelStore(TinyLanguage.fromId(selection)).isInstalled()
                }
                if (needsDownload) {
                    notify(buildNotification(getString(R.string.refine_tiny_downloading), -1, id))
                    ProcessLog.log("rapikan", "id=$id mengunduh model TinyASR untuk pilihan bahasa $selection")
                    container.downloadTinySelection(selection)
                }
            }
            if (id in cancelled) return TinyOutcome(false, true, null)
            if (TinyCatalog.isAuto(selection)) detectTinyLanguage(audio, fromMs, toMs, id)
            else TinyLanguage.fromId(selection)
        } catch (t: Throwable) {
            ProcessLog.log("rapikan", "id=$id model TinyASR gagal disiapkan: ${t.message}")
            return TinyOutcome(false, false, getString(R.string.refine_error_tiny_model, t.message ?: t.javaClass.simpleName))
        }
        val store = container.tinyModelStore(language)
        ProcessLog.log(
            "rapikan",
            "id=$id TinyASR bahasa=${language.id} (pilihan $selection), audio ${(toMs - fromMs) / 60_000} menit" +
                (range?.let { " (bagian ${it.fromMs / 60_000}–${it.toMs / 60_000} menit)" } ?: ""),
        )
        lastProgressAt.set(SystemClock.uptimeMillis())

        // Beri tempat: model live sherpa (±340 MB) tidak perlu ikut dimuat.
        LiveModel.release("Rapikan TinyASR")
        val glossary = Glossary.load(db)
        val terms = runCatching { db.termDao().getAll().joinToString(", ") { it.term } }.getOrDefault("")
        val wall = SpeedMeter()
        var aborted = false
        var tiny: TinyAsrEngine? = null
        // Potongan mentah file pass per kata/frasa; digabung jadi kalimat
        // sebelum disimpan (lihat TinySentenceMerger).
        val merger = TinySentenceMerger()
        try {
            tiny = withContext(Dispatchers.IO) { TinyAsrEngine(store, WorkPower.heavyThreads) }
            tiny.fileStart(rec.title, terms)
            var fedMs = resumeFromMs
            var lastSave = SystemClock.elapsedRealtime()
            var lastLog = SystemClock.elapsedRealtime()
            var lastNotify = 0L
            val t0 = SystemClock.elapsedRealtime()
            RandomAccessFile(audio, "r").use { raf ->
                raf.seek(44L + resumeFromMs * 32L)
                val chunk = ShortArray(TINY_CHUNK_SAMPLES)
                while (fedMs < toMs) {
                    if (id in cancelled || ImportController.isCancelled(id)) {
                        cancelled.add(id)
                        aborted = true
                        break
                    }
                    if (WorkPower.recordingActive) {
                        withContext(Dispatchers.IO) { saveTinyCheckpoint(id, totalSec, fromMs, fresh, key) }
                        yieldToRecording(id, lastProgressAt)
                        if (id in cancelled || ImportController.isCancelled(id)) {
                            cancelled.add(id)
                            aborted = true
                            break
                        }
                        ProcessLog.log("rapikan", "id=$id TinyASR dilanjutkan setelah merekam, ${fedMs / 1000}s")
                    }
                    val want = minOf(chunk.size.toLong(), (toMs - fedMs) * 16L).toInt()
                    if (want <= 0) break
                    val got = withContext(Dispatchers.IO) { readShorts(raf, chunk, want) }
                    if (got <= 0) break
                    withContext(whisperDispatcher) {
                        tiny.filePush(chunk, got)
                        drainTinyPieces(tiny, id, fresh, merger, resumeFromMs, fromMs, toMs)
                    }
                    fedMs += got * 1000L / 16_000
                    lastProgressAt.set(SystemClock.uptimeMillis())
                    val decodedMs = resumeFromMs + (tiny.filePositionSec().coerceAtLeast(0f) * 1000).toLong()
                    val p = ((decodedMs - fromMs).toFloat() / (toMs - fromMs)).coerceIn(0f, 1f)
                    ImportController.set(id, p, JobKind.REFINE)
                    if (SystemClock.elapsedRealtime() - lastSave >= CHECKPOINT_EVERY_MS) {
                        lastSave = SystemClock.elapsedRealtime()
                        withContext(Dispatchers.IO) { saveTinyCheckpoint(id, totalSec, fromMs, fresh, key) }
                    }
                    if (SystemClock.elapsedRealtime() - lastLog >= PROGRESS_LOG_MS) {
                        lastLog = SystemClock.elapsedRealtime()
                        ProcessLog.log(
                            "rapikan",
                            "id=$id TinyASR ${(p * 100).toInt()}% segmen=${fresh.size} " +
                                "posisi=${decodedMs / 1000}s/${toMs / 1000}s; ${ProcessLog.briefState(this)}",
                        )
                    }
                    val now = System.nanoTime() / 1_000_000
                    if (now - lastNotify >= 1_000) {
                        lastNotify = now
                        notify(buildNotification(rec.title, (p * 100).toInt(), id))
                    }
                }
            }
            if (!aborted) {
                withContext(whisperDispatcher) {
                    tiny.fileFinish()
                    while (drainTinyPieces(tiny, id, fresh, merger, resumeFromMs, fromMs, toMs) > 0) {
                        // kuras sampai tidak ada potongan lagi
                    }
                    // Kalimat terakhir yang belum bertanda akhir tetap disimpan.
                    merger.flush()?.let { fresh += it.toSegment(id, fromMs, toMs) }
                }
                lastProgressAt.set(SystemClock.uptimeMillis())
            }
            wall.add(toMs - fromMs, SystemClock.elapsedRealtime() - t0)
        } catch (e: CancellationException) {
            // Layanan dihentikan sistem: simpan titik simpan, lalu teruskan pembatalan
            // supaya pemanggil mencatatnya sebagai lanjut-nanti, bukan galat.
            runCatching { saveTinyCheckpoint(id, totalSec, fromMs, fresh, key) }
            throw e
        } catch (t: Throwable) {
            if (id in cancelled) aborted = true
            else return TinyOutcome(false, false, t.message ?: t.javaClass.simpleName)
        } finally {
            tiny?.let {
                runCatching { it.fileFree() }
                runCatching { it.close() }
            }
        }
        if (aborted) {
            withContext(Dispatchers.IO) { saveTinyCheckpoint(id, totalSec, fromMs, fresh, key) }
            return TinyOutcome(false, true, null)
        }
        if (!glossary.isEmpty) {
            for (i in fresh.indices) fresh[i] = fresh[i].copy(text = glossary.apply(fresh[i].text))
        }
        if (fresh.isEmpty()) return TinyOutcome(false, false, getString(R.string.refine_error_empty))
        fresh.sortBy { it.startMs }
        if (range != null) container.recordings.replaceTranscriptRange(id, fromMs, toMs, fresh)
        else container.recordings.replaceTranscript(id, fresh)
        ProcessLog.log(
            "rapikan",
            "id=$id TinyASR selesai: ${fresh.size} segmen, RTF=${ThreadTuner.fmt(wall.rtf)} " +
                "(${wall.procMs / 60_000} menit untuk ${wall.audioMs / 60_000} menit audio)",
        )
        if (wall.audioMs >= 5 * 60_000L) RefineSpeed.save(this, ENGINE_TINYASR, wall.rtf)
        return TinyOutcome(true, false, null)
    }

    /**
     * Kuras potongan jadi file pass, gabungkan jadi kalimat, simpan kalimat
     * yang selesai ke [fresh]; mengembalikan jumlah potongan mentah yang
     * terlihat (termasuk duplikat). Kalimat yang sedang digabung tinggal di
     * [merger] dan tidak masuk titik simpan, jadi resume mengulang dari
     * akhir kalimat terakhir tersimpan.
     */
    private fun drainTinyPieces(
        tiny: TinyAsrEngine, id: Long, fresh: MutableList<Segment>, merger: TinySentenceMerger,
        resumeFromMs: Long, fromMs: Long, toMs: Long,
    ): Int {
        var seen = 0
        while (true) {
            val pieces = tiny.fileNext()
            if (pieces.isEmpty()) return seen
            seen += pieces.size
            for (piece in pieces) {
                val startMs = resumeFromMs + piece.startMs
                val endMs = resumeFromMs + piece.endMs
                if (TinyRefinePlan.isDuplicate(startMs, endMs, resumeFromMs) && resumeFromMs > fromMs) continue
                val text = HallucinationFilter.clean(piece.text)
                if (text.isBlank()) continue
                for (sentence in merger.add(text, startMs, endMs, piece.sure)) {
                    fresh += sentence.toSegment(id, fromMs, toMs)
                }
            }
        }
    }

    private fun TinySentence.toSegment(id: Long, fromMs: Long, toMs: Long) = Segment(
        recordingId = id,
        startMs = startMs.coerceIn(fromMs, toMs),
        endMs = endMs.coerceIn(fromMs, toMs),
        text = text,
        doubts = doubts,
        wordTimes = wordTimes,
    )

    private fun saveTinyCheckpoint(id: Long, totalSec: Int, fromMs: Long, fresh: List<Segment>, key: String) {
        val nextSec = ((TinyRefinePlan.resumeFromMs(fresh.map { it.endMs }, fromMs) - fromMs) / 1000)
            .toInt().coerceIn(0, totalSec)
        saveCheckpoint(id, totalSec, nextSec, fresh, key)
    }

    /**
     * Mode Otomatis untuk Rapikan: tinylid mendengar awal rentang audio
     * (percobaan 4/6/8/10 detik, ambang sama dengan live), lalu bahasa dikunci.
     * Ragu/tidak ada ucapan = bahasa manual terakhir.
     */
    private suspend fun detectTinyLanguage(audio: File, fromMs: Long, toMs: Long, id: Long): TinyLanguage {
        val fallback = TinyLanguage.fromId(container.settings.tinyLastManualLanguage)
        val vadPath = TinyCatalog.autoCandidates.firstOrNull()
            ?.let { File(container.tinyModelStore(it).dir, TinyModelStore.VAD).path }
            ?: return fallback
        val headSamples = minOf(10L * 16_000, (toMs - fromMs) * 16L).toInt()
        if (headSamples < 16_000) return fallback
        val head = ShortArray(headSamples)
        val got = withContext(Dispatchers.IO) {
            RandomAccessFile(audio, "r").use { raf ->
                raf.seek(44L + fromMs * 32L)
                readShorts(raf, head, headSamples)
            }
        }
        if (got < 16_000) return fallback
        val lid = try {
            TinyLidEngine(container.tinyLidStore, vadPath)
        } catch (t: Throwable) {
            ProcessLog.log("rapikan", "id=$id tinylid gagal dimuat (${t.message}), pakai ${fallback.id}")
            return fallback
        }
        lid.use {
            for (sec in intArrayOf(4, 6, 8, 10)) {
                val n = minOf(sec * 16_000, got)
                val hit = it.detect(head, n, TinyCatalog.autoCandidateIds)
                ProcessLog.log(
                    "rapikan",
                    "id=$id tinylid ${n * 1000 / 16_000} ms -> " +
                        (hit?.let { h -> "${h.first} p=${"%.2f".format(h.second)}" } ?: "tidak ada ucapan"),
                )
                if (hit != null && hit.second >= TINY_DETECT_MIN_PROBABILITY) {
                    return TinyLanguage.fromId(hit.first)
                }
                if (n >= got) break
            }
        }
        ProcessLog.log("rapikan", "id=$id tinylid ragu/tidak ada ucapan, pakai cadangan ${fallback.id}")
        return fallback
    }

    /**
     * Bahasa untuk Whisper: mengikuti pilihan bahasa di Pengaturan. Otomatis = Whisper sendiri mendengar beberapa
     * potongan di sepanjang rekaman (RefineLanguage), jadi tidak butuh model tambahan dan tetap offline.
     */
    private suspend fun whisperLanguage(
        audio: File, whisper: WhisperEngine, chunks: List<ChunkRange>, mask: BooleanArray, id: Long, lastProgressAt: AtomicLong,
    ): String {
        val selection = container.settings.tinyLanguage.value
        if (!TinyCatalog.isAuto(selection)) return TinyLanguage.fromId(selection).id
        val fallback = TinyLanguage.fromId(container.settings.tinyLastManualLanguage).id
        val t0 = SystemClock.elapsedRealtime()
        val shares = ArrayList<Float>()
        RandomAccessFile(audio, "r").use { raf ->
            for (c in RefineLanguage.probes(chunks, mask, MIN_SPEECH_FRAMES)) {
                if (id in cancelled) throw CancellationException("dibatalkan saat bahasa dideteksi")
                val from = ChunkPlanner.framesToSamples(c.startFrame)
                val n = ChunkPlanner.framesToSamples(c.endFrame) - from
                val part = withContext(Dispatchers.IO) { readFloat(raf, from, n) }
                val probs = withContext(whisperDispatcher) { whisper.languageProbs(part, n, RefineLanguage.PROBE_IDS) }
                lastProgressAt.set(SystemClock.uptimeMillis())
                RefineLanguage.englishShare(probs)?.let { shares += it }
                if (RefineLanguage.settled(shares)) break
            }
        }
        val chosen = RefineLanguage.decide(shares, fallback)
        ProcessLog.log(
            "rapikan",
            "id=$id bahasa otomatis -> $chosen (peluang Inggris ${shares.joinToString { ThreadTuner.fmt(it.toDouble()) }.ifEmpty { "tidak terbaca" }}), " +
                "${SystemClock.elapsedRealtime() - t0} ms",
        )
        return chosen
    }

    private fun readShorts(raf: RandomAccessFile, out: ShortArray, want: Int): Int {
        val bytes = ByteArray(want * 2)
        var read = 0
        while (read < bytes.size) {
            val n = raf.read(bytes, read, bytes.size - read)
            if (n < 0) break
            read += n
        }
        val count = read / 2
        val sb = ByteBuffer.wrap(bytes, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        sb.get(out, 0, count)
        return count
    }

    /** Kode bahasa Whisper untuk proses yang sedang berjalan. */
    private var language = RefineLanguage.INDONESIA
    private val yieldLock = Any()
    @Volatile private var yielded = false

    private suspend fun yieldToRecording(id: Long, lastProgressAt: AtomicLong) = WorkPower.yieldToRecording(
        onWaiting = {
            ProcessLog.log("rapikan", "id=$id dijeda selama merekam")
            notify(buildNotification(getString(R.string.job_paused_recording), -1, id))
        },
        onTick = { lastProgressAt.set(SystemClock.uptimeMillis()) },
        cancelled = { id in cancelled || ImportController.isCancelled(id) },
    )

    /**
     * Notula 0.3.3: sekali per model, ubah unduhan q5_0 menjadi q8_0 sebelum dipakai. Gagal (mis. ruang simpan kurang)
     * tidak menghentikan Rapikan: unduhan asli tetap dipakai.
     */
    private suspend fun rebuildModel(
        store: WhisperModelStore, id: Long, modelId: String, lastProgressAt: AtomicLong,
    ): Boolean {
        val t0 = SystemClock.elapsedRealtime()
        var lastPercent = -1
        val err = withContext(Dispatchers.IO) {
            store.buildFast(WorkPower.heavyThreads) { p ->
                lastProgressAt.set(SystemClock.uptimeMillis())
                val percent = (p * 100).toInt()
                if (percent != lastPercent) {
                    lastPercent = percent
                    notify(buildNotification(getString(R.string.refine_notif_rebuilding), percent, id))
                }
                id !in cancelled
            }
        }
        ProcessLog.log("rapikan", "id=$id buat ulang model $modelId ke q8_0: ${err ?: "berhasil"}, ${SystemClock.elapsedRealtime() - t0} ms")
        if (err == null) RefineSpeed.clear(this, modelId)
        return err == null
    }

    /**
     * Transkripsi rentang sampel [fromSample, toSample) dan tambahkan segmen yang lolos penyaringan ke [fresh].
     * Mengembalikan jumlah segmen yang diterima.
     */
    private suspend fun runRange(
        raf: RandomAccessFile,
        whisper: WhisperEngine,
        id: Long,
        mask: BooleanArray,
        fromSample: Int,
        toSample: Int,
        covered: MutableList<LongRange>,
        fresh: MutableList<Segment>,
        label: String,
        prompt: String = "",
        liveSpans: List<LiveSpan> = emptyList(),
    ): Int {
        val len = toSample - fromSample
        if (len <= 0) return 0
        val part = withContext(Dispatchers.IO) { readFloat(raf, fromSample, len) }
        // Notula 0.2.8: jendela encoder sebanding dengan panjang potongan (50 frame/dtk + margin), seperti `-ac auto`
        // di docs/benchmark.md (medium q8_0: WER 4,9%, RTF ±0,5). Sebelumnya selalu 30 dtk penuh, sehingga potongan
        // pendek dan pengisian celah (1–3 dtk) sama mahalnya dengan potongan 30 dtk.
        // Notula 0.3.3: model turbo dikecualikan (WhisperVariant.fullWindow).
        val audioCtx = if (fullWindow) FULL_AUDIO_CTX else minOf(FULL_AUDIO_CTX, (len * 50L / 16_000).toInt() + AUDIO_CTX_MARGIN)
        val threads = tuner?.next() ?: WorkPower.heavyThreads
        val t0 = SystemClock.elapsedRealtime()
        val segs = withContext(whisperDispatcher) { whisper.transcribe(part, len, audioCtx, prompt, threads, language) }
        if (yielded) return 0 // dihentikan di tengah; potongan ini diulang dari awal
        val procMs = SystemClock.elapsedRealtime() - t0
        val audioMs = len * 1000L / 16_000
        meter?.add(audioMs, procMs)
        tuner?.report(threads, audioMs, procMs)?.let { ProcessLog.log("rapikan", "id=$id $it") }
        val baseMs = fromSample * 1000L / 16_000
        Log.i(TAG, "$label ${baseMs / 1000.0}s +${len / 16000.0}s -> ${segs.size} segmen, $procMs ms, $threads utas")
        var accepted = 0
        for (s in segs) {
            val absStart = baseMs + s.startMs
            val absEnd = baseMs + s.endMs
            val fromFrame = (absStart / ChunkPlanner.FRAME_MS).toInt()
            val toFrame = (absEnd / ChunkPlanner.FRAME_MS).toInt() + 1
            val voiced = ChunkPlanner.countSpeechFrames(mask, fromFrame, toFrame)
            val cleaned = HallucinationFilter.clean(s.text)
            val liveSupport = SegmentGate.liveSupports(cleaned, absStart, absEnd, liveSpans)
            val text = SegmentGate.stripUnsupportedStock(cleaned, liveSpans.isNotEmpty(), liveSupport)
            Log.i(TAG, "  seg %.1f-%.1f suara=%d nsp=%.2f | %s".format(absStart / 1000.0, absEnd / 1000.0, voiced, s.noSpeechProb, s.text))
            // Tanpa suara di rentang waktunya = halusinasi pada senyap/noise. Titik tengah yang sudah tercakup =
            // duplikat dari potongan sebelumnya.
            if (!SegmentGate.accept(text, voiced, liveSpans.isNotEmpty(), liveSupport)) {
                if (text.isNotBlank()) Log.i(TAG, "  -> ditolak: %s".format(text))
                continue
            }
            val mid = (absStart + absEnd) / 2
            if (covered.any { mid in it }) continue
            fresh += Segment(recordingId = id, startMs = absStart, endMs = absEnd, text = text)
            covered += absStart..absEnd
            accepted++
        }
        return accepted
    }

    /** Notula 0.2.11: titik simpan Rapikan = potongan berikutnya + segmen yang sudah jadi. */
    private fun saveCheckpoint(id: Long, chunkCount: Int, next: Int, fresh: List<Segment>, rangeKey: String) {
        runCatching {
            getSharedPreferences(CKPT_RANGE_PREFS, MODE_PRIVATE).edit().putString(id.toString(), rangeKey).commit()
            val bytes = Checkpoints.encodeRefine(
                Checkpoints.Refine(chunkCount, next, fresh.map { Checkpoints.RefineSeg(it.startMs, it.endMs, it.text, it.doubts, it.wordTimes) }),
            )
            PendingJobs.writeCheckpoint(this, id, JobKind.REFINE, bytes)
        }.onFailure { Log.w(TAG, "titik simpan gagal: ${it.message}") }
    }

    /** Mengembalikan potongan pertama yang belum diproses; segmen yang sudah jadi ditambahkan ke [into]. */
    private fun loadCheckpoint(id: Long, chunkCount: Int, into: MutableList<Segment>, rangeKey: String): Int {
        val c = PendingJobs.readCheckpoint(this, id, JobKind.REFINE)?.let(Checkpoints::decodeRefine) ?: return 0
        // Notula 0.2.14: titik simpan dari bagian lain (atau seluruh rekaman) tidak dipakai untuk bagian ini.
        val savedKey = getSharedPreferences(CKPT_RANGE_PREFS, MODE_PRIVATE).getString(id.toString(), "").orEmpty()
        if (savedKey != rangeKey) {
            ProcessLog.log("rapikan", "id=$id titik simpan untuk bagian atau bahasa lain, mulai dari awal bagian ini")
            return 0
        }
        if (c.chunkCount != chunkCount) {
            ProcessLog.log("rapikan", "id=$id titik simpan tidak cocok (${c.chunkCount} vs $chunkCount potongan), mulai dari awal")
            return 0
        }
        c.segments.forEach { into += Segment(recordingId = id, startMs = it.startMs, endMs = it.endMs, text = it.text, doubts = it.doubts, wordTimes = it.wordTimes) }
        ProcessLog.log("rapikan", "id=$id melanjutkan dari potongan ${c.next}/$chunkCount (${(c.fraction * 100).toInt()}%), ${c.segments.size} segmen")
        return c.next
    }

    private fun readFloat(raf: RandomAccessFile, startSample: Int, n: Int): FloatArray {
        val bytes = ByteArray(n * 2)
        raf.seek(44L + startSample * 2L)
        raf.readFully(bytes)
        val sb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(n) { sb.get() / 32768f }
    }

    // ---------------------------------------------------------------- notifikasi & wake lock

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.refine_channel_name), NotificationManager.IMPORTANCE_LOW)
                    .apply { setShowBadge(false) },
            )
        }
    }

    private fun notify(n: Notification) = getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n)

    private fun buildNotification(title: String, percent: Int, recordingId: Long): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_transcribing)
            .setContentTitle(
                if (percent >= 0) getString(R.string.notif_title_percent, getString(R.string.refine_notif_title), percent)
                else getString(R.string.refine_notif_title),
            )
            .setContentText(title)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
        if (recordingId > 0) {
            val cancel = PendingIntent.getService(
                this, recordingId.toInt() + 100_000,
                Intent(this, RefineService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, recordingId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(0, getString(R.string.import_cancel), cancel)
        }
        return b.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = WorkPower.newWakeLock(this, "refine")
            .apply { acquire(10L * 60 * 60 * 1000) }
        ProcessLog.log("rapikan", "wake lock dipegang (${WorkPower.wakeLockTag("refine")})")
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) ProcessLog.log("rapikan", "wake lock dilepas")
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        ProcessLog.log("rapikan", "aplikasi diusap dari daftar terbaru; antrean=${pending.get()}")
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        ProcessLog.log("rapikan", "layanan berhenti (onDestroy), antrean=${pending.get()}")
        releaseWakeLock()
        engine?.abort()
        scope.cancel()
        whisperDispatcher.close()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "refine"
        private const val NOTIF_ID = 1003
        /** Potongan maksimum untuk Whisper. Lebih pendek = lebih jarang berhenti dini. */
        private const val MAX_CHUNK_SEC = 20f
        private const val MAX_GAP_PASSES = 2
        private const val FULL_AUDIO_CTX = 1500
        private const val AUDIO_CTX_MARGIN = 100
        /** Potongan dengan suara kurang dari 0,4 dtk dilewati tanpa Whisper. */
        private const val MIN_SPEECH_FRAMES = 20
        /** Notula 0.2.6: Rapikan dihentikan bila satu potongan tidak selesai dalam waktu ini. */
        private const val STALL_TIMEOUT_MS = 10L * 60 * 1000

        /** Segmen dengan kurang dari 0,2 dtk suara di rentang waktunya dibuang. */

        private const val TAG = "Refine"
        private const val CHECKPOINT_EVERY_MS = 15_000L
        private const val PROGRESS_LOG_MS = 60_000L

        const val ACTION_REFINE = "id.tragulus.kerani.action.REFINE"
        const val ACTION_CANCEL = "id.tragulus.kerani.action.REFINE_CANCEL"
        const val EXTRA_ID = "recording_id"
        const val EXTRA_PROMPT_MODE = "prompt_mode"
        const val EXTRA_FROM_MS = "from_ms"
        const val EXTRA_TO_MS = "to_ms"
        const val EXTRA_ENGINE = "engine"
        /** Id mesin Rapikan cepat TinyASR di Pengaturan/antrean. */
        const val ENGINE_TINYASR = "tinyasr"
        /** Penanda sumber transkrip per rekaman ("tinyasr"/"medium"/"turbo"). */
        const val SOURCE_PREFS = "refine_source"
        private const val TINY_CHUNK_SAMPLES = 5 * 16_000
        private const val TINY_DETECT_MIN_PROBABILITY = 0.60f
        private const val CKPT_RANGE_PREFS = "refine_ckpt_range"

        /** Dipilih lewat pengukuran, lihat docs/benchmark.md §6f. */
        val DEFAULT_PROMPT_MODE = PromptMode.NONE

        fun enqueue(
            context: Context, recordingId: Long, promptMode: PromptMode? = null,
            range: RefineRange? = null, engine: String? = null,
        ) {
            PendingJobs.add(context, recordingId, JobKind.REFINE, RefineExtra.encode(promptMode?.name, range, engine))
            ContextCompat.startForegroundService(
                context,
                Intent(context, RefineService::class.java)
                    .setAction(ACTION_REFINE)
                    .putExtra(EXTRA_ID, recordingId)
                    .apply { promptMode?.let { putExtra(EXTRA_PROMPT_MODE, it.name) } }
                    .apply { range?.let { putExtra(EXTRA_FROM_MS, it.fromMs).putExtra(EXTRA_TO_MS, it.toMs) } }
                    .apply { engine?.let { putExtra(EXTRA_ENGINE, it) } },
            )
        }

        fun cancel(context: Context, recordingId: Long) {
            context.startService(
                Intent(context, RefineService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, recordingId),
            )
        }
    }
}
