package id.tragulus.kerani.importer

import id.tragulus.kerani.asr.RecordingLanguage
import id.tragulus.kerani.util.WorkPower
import id.tragulus.kerani.speakers.SpeakerFollower
import id.tragulus.kerani.glossary.Glossary
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import id.tragulus.kerani.MainActivity
import id.tragulus.kerani.KeraniApp
import id.tragulus.kerani.R
import id.tragulus.kerani.asr.AsrEvent
import id.tragulus.kerani.asr.HallucinationFilter
import id.tragulus.kerani.asr.LiveModel
import id.tragulus.kerani.asr.StreamingAsr
import id.tragulus.kerani.asr.TinyAsrEngine
import id.tragulus.kerani.asr.TinyCatalog
import id.tragulus.kerani.asr.TinyLanguage
import id.tragulus.kerani.asr.TinyLidEngine
import id.tragulus.kerani.asr.TinyModelStore
import id.tragulus.kerani.refine.TinyRefinePlan
import id.tragulus.kerani.refine.TinySentenceMerger
import id.tragulus.kerani.audio.AudioFileDecoder
import id.tragulus.kerani.audio.UnsupportedAudioException
import id.tragulus.kerani.audio.WavWriter
import id.tragulus.kerani.data.db.Recording
import id.tragulus.kerani.data.db.RecordingStatus
import id.tragulus.kerani.data.db.Segment
import id.tragulus.kerani.recording.RecordingLimits
import id.tragulus.kerani.util.ProcessLog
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Mengimpor berkas audio: dekode ke 16 kHz mono sambil menulis WAV (untuk diputar ulang) dan mentranskrip
 * satu pass. Mesinnya mengikuti pilihan mesin di Pengaturan: TinyASR (bawaan, file pass) atau Sherpa
 * (tambahan opsional, hanya bila dipilih eksplisit). Berjalan sebagai foreground service agar selamat
 * bila aplikasi ditutup. Beberapa berkas diproses berurutan.
 */
class ImportService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + WorkPower.heavyDispatcher("notula-impor"))
    private val jobs = Channel<Long>(Channel.UNLIMITED)
    private val queued = ConcurrentHashMap.newKeySet<Long>()
    private val pending = AtomicInteger(0)
    private val cancelled = ConcurrentHashMap.newKeySet<Long>()
    private var workerStarted = false
    private var wakeLock: PowerManager.WakeLock? = null

    private val container get() = (application as KeraniApp).container
    private val db get() = container.database

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_IMPORT -> {
                val uri = intent.data ?: run { stopIfIdle(); return START_NOT_STICKY }
                if (!startFg()) { stopIfIdle(); return START_NOT_STICKY }
                pending.incrementAndGet()
                acquireWakeLock()
                ProcessLog.log("impor", "mulai impor; ${ProcessLog.briefState(this)}")
                scope.launch(Dispatchers.IO) {
                    val id = createRow(uri)
                    // Notula 0.2.13: dicatat dulu, agar impor yang terputus bisa diulang/dilanjutkan.
                    PendingJobs.setImportSource(this@ImportService, id, uri.toString())
                    PendingJobs.add(this@ImportService, id, JobKind.TRANSCRIBE)
                    queued.add(id)
                    jobs.send(id)
                }
                startWorker()
            }
            ACTION_CONTINUE -> {
                // Notula 0.2.13: lanjutkan transkripsi pertama (impor atau rekaman) dari segmen terakhir yang tersimpan.
                val id = intent.getLongExtra(EXTRA_ID, 0L)
                val started = startFg()
                val stale = (flags and START_FLAG_REDELIVERY) != 0 && !PendingJobs.contains(this, id, JobKind.TRANSCRIBE)
                ProcessLog.log("impor", "lanjutkan id=$id fg=$started basi=$stale ganda=${id in queued}")
                if (id <= 0 || !started || stale || !queued.add(id)) {
                    stopIfIdle()
                    return START_NOT_STICKY
                }
                pending.incrementAndGet()
                acquireWakeLock()
                ImportController.begin(id, JobKind.TRANSCRIBE)
                jobs.trySend(id)
                startWorker()
                return START_REDELIVER_INTENT
            }
            ACTION_CANCEL -> {
                val id = intent.getLongExtra(EXTRA_ID, 0L)
                ProcessLog.log("impor", "Batal id=$id")
                cancelled.add(id)
            }
            else -> stopIfIdle()
        }
        return START_NOT_STICKY
    }

    private fun startFg(): Boolean {
        createChannel()
        return runCatching {
            ServiceCompat.startForeground(
                this, NOTIF_ID, buildNotification(getString(R.string.import_notif_preparing), -1, 0L),
                WorkPower.processingServiceType(),
            )
        }.isSuccess
    }

    private fun stopIfIdle() {
        if (pending.get() == 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startWorker() {
        if (workerStarted) return
        workerStarted = true
        scope.launch {
            for (id in jobs) {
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

    private suspend fun createRow(uri: Uri): Long {
        val name = displayName(uri)
        val title = name?.substringBeforeLast('.', name)?.ifBlank { null } ?: getString(R.string.import_default_title)
        return db.recordingDao().insert(
            Recording(
                title = title,
                createdAt = System.currentTimeMillis(),
                status = RecordingStatus.MENTRANSKRIP.name,
            ),
        ).also { ImportController.begin(it, JobKind.TRANSCRIBE) }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment

    // ---------------------------------------------------------------- proses satu rekaman

    private fun isCancelled(id: Long) = id in cancelled || ImportController.isCancelled(id)

    /**
     * Pipeline satu pass: hasil dekode langsung ditulis ke WAV DAN diumpankan ke ASR pada putaran yang sama,
     * bukan dekode utuh dulu baru transkripsi. Segmen disimpan satu per satu dan WAV parsial dipertahankan,
     * jadi bila HP menghentikan Kerani di tengah jalan, proses berikutnya melanjutkan dekode dari akhir WAV
     * yang sudah ada dan transkripsi dari akhir segmen terakhir — bukan dari nol. (Dulu dekode serial tanpa
     * checkpoint: berkas 94 menit tidak pernah lolos tahap dekode di HP yang membunuh aplikasi latar.)
     *
     * Bila sumber impor sudah selesai didekode (WAV utuh, sumber dicabut), jalurnya transkripsi WAV saja.
     */
    private suspend fun process(id: Long) {
        val dao = db.recordingDao()
        // Notula 0.3.4: rekaman yang dibuang sesaat setelah berhenti tidak ditranskripsi lagi.
        if (db.trashDao().contains(id)) { ImportController.clear(id); PendingJobs.remove(this, id, JobKind.TRANSCRIBE); return }
        val rec = dao.getById(id) ?: run { ImportController.clear(id); PendingJobs.discard(this, id, JobKind.TRANSCRIBE); return }
        val ctx = currentCoroutineContext()
        var asr: StreamingAsr? = null
        var tiny: TinyAsrEngine? = null
        var engineId = ImportEnginePlan.TINYASR
        var error: String? = null
        var success = false
        var newSegments = 0
        var modelMissing = false
        var heldHeavy = false
        var follower: SpeakerFollower? = null
        var lastNotify = 0L
        var lastLog = android.os.SystemClock.elapsedRealtime()

        try {
            val store = container.modelStore
            // Mesin saat job diantrekan/dijalankan pertama kali ikut tersimpan di
            // PendingJobs.extra, jadi resume tidak berganti mesin di tengah jalan
            // hanya karena Pengaturan berubah. Belum tersimpan: ikuti pilihan
            // mesin Pengaturan (TinyASR bawaan; Sherpa hanya bila dipilih).
            val storedEngine = PendingJobs.all(this)
                .firstOrNull { it.id == id && it.kind == JobKind.TRANSCRIBE }?.extra
            engineId = ImportEnginePlan.resolve(storedEngine, container.settings.liveEngine.value)
            PendingJobs.add(this, id, JobKind.TRANSCRIBE, engineId)
            // Model Sherpa ±340 MB hanya disyaratkan bila Sherpa memang dipilih;
            // impor TinyASR tidak memicu unduhan/preload Sherpa.
            if (engineId == ImportEnginePlan.SHERPA && !store.isInstalled()) {
                throw IllegalStateException(getString(R.string.import_error_no_model))
            }
            ProcessLog.log("impor", "id=$id mesin=$engineId")

            // Bergiliran dengan Rapikan/Kenali pembicara: ketiganya memakai semua inti cepat.
            heldHeavy = WorkPower.acquireHeavy(
                onWaiting = { notify(buildNotification(getString(R.string.job_waiting_other), -1, id)) },
                cancelled = { isCancelled(id) },
            )
            if (!heldHeavy) throw CancellationException("dibatalkan saat menunggu giliran")
            dao.update(rec.copy(status = RecordingStatus.MENTRANSKRIP.name, error = null))

            val source = PendingJobs.importSource(this, id)
            val wavFile = rec.audioPath?.let(::File)
                ?: File(File(filesDir, "recordings").apply { mkdirs() }, "$id.wav")
            val decodedSamples = if (wavFile.exists()) ((wavFile.length() - WAV_HEADER) / 2).coerceAtLeast(0L) else 0L

            // Total sampel: dari metadata sumber bila masih mendekode, dari WAV bila sudah utuh.
            var durationMs = rec.durationMs
            var info: AudioFileDecoder.Info? = null
            if (source != null) {
                info = AudioFileDecoder(this).probe(Uri.parse(source))
                ProcessLog.log(
                    "impor",
                    "id=$id sumber mime=${info.mime} rate=${info.sampleRate} kanal=${info.channels} " +
                        "durasi=${info.durationMs}ms terdekode=$decodedSamples sampel",
                )
                if (info.durationMs > 0) {
                    durationMs = info.durationMs
                    val need = (info.durationMs * BYTES_PER_MS - decodedSamples * 2).coerceAtLeast(0L) +
                        RecordingLimits.MIN_FREE_BYTES
                    if (StatFs(filesDir.absolutePath).availableBytes < need) {
                        throw IllegalStateException(getString(R.string.import_error_storage))
                    }
                }
                dao.getById(id)?.let {
                    dao.update(it.copy(audioPath = wavFile.absolutePath, durationMs = if (durationMs > 0) durationMs else it.durationMs))
                }
            } else if (!wavFile.exists()) {
                throw IllegalStateException(getString(R.string.refine_error_no_audio))
            }
            val totalSamples = maxOf(
                if (durationMs > 0) durationMs * SAMPLE_RATE / 1000 else 0L,
                decodedSamples,
            )
            if (isCancelled(id)) return

            // Pembicara dikenali sambil transkripsi berjalan, jadi sesudahnya tinggal sisa sebentar.
            follower = SpeakerFollower.start(this, id, wavFile)

            val existing = db.segmentDao().getAll(id)
            val resumeSample = Checkpoints.transcriptResumeSample(existing.map { it.endMs }, totalSamples)
                .coerceAtMost(if (source != null) decodedSamples else totalSamples)
            if (resumeSample > 0 && totalSamples > 0) {
                val f = resumeSample.toFloat() / totalSamples
                ImportController.resumed(id, JobKind.TRANSCRIBE, f)
                ProcessLog.log("impor", "id=$id melanjutkan dari ${(f * 100).toInt()}% (${existing.size} segmen tersimpan)")
            }
            val glossary = Glossary.load(db)
            val baseMs = resumeSample * 1000L / SAMPLE_RATE
            val merger = TinySentenceMerger()
            val tinySelection = container.settings.tinyLanguage.value
            var tinyDecided = engineId != ImportEnginePlan.TINYASR || !TinyCatalog.isAuto(tinySelection)

            suspend fun saveSentence(startMs: Long, endMs: Long, text: String, doubts: String, wordTimes: String) {
                db.segmentDao().insert(
                    Segment(recordingId = id, startMs = startMs, endMs = endMs, text = glossary.apply(text), doubts = doubts, wordTimes = wordTimes),
                )
                newSegments++
            }

            suspend fun save(events: List<AsrEvent>) {
                for (e in events) {
                    if (e is AsrEvent.Final) saveSentence(baseMs + e.startMs, baseMs + e.endMs, e.text, e.doubts, e.wordTimes)
                }
            }

            // Posisi audio yang sudah diumpankan ke ASR dan yang sudah terproses ASR;
            // persen kartu = terproses / total, tanpa bobot tahap.
            var fedPos = resumeSample
            var processedPos = resumeSample
            fun report(stage: JobStage) {
                if (totalSamples <= 0) return
                val f = (processedPos.toFloat() / totalSamples).coerceIn(0f, 1f)
                ImportController.set(id, f, JobKind.TRANSCRIBE, stage)
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastNotify >= 1_000) {
                    lastNotify = now
                    notify(buildNotification(rec.title, (f * 100).toInt(), id))
                }
                if (now - lastLog >= 60_000) {
                    lastLog = now
                    ProcessLog.log("impor", "id=$id tahap=$stage ${(f * 100).toInt()}%; ${ProcessLog.briefState(this)}")
                }
            }

            suspend fun yieldIfRecording() {
                WorkPower.yieldToRecording(
                    onWaiting = { notify(buildNotification(getString(R.string.job_paused_recording), -1, id)) },
                ) { isCancelled(id) }
            }

            // ---- TinyASR file pass: potongan mentah digabung jadi kalimat sebelum disimpan
            suspend fun drainTiny() {
                val engine = tiny ?: return
                while (true) {
                    val pieces = engine.fileNext()
                    if (pieces.isEmpty()) break
                    for (piece in pieces) {
                        val startMs = baseMs + piece.startMs
                        val endMs = baseMs + piece.endMs
                        // Umpan ulang saat resume: potongan yang sudah terwakili
                        // segmen tersimpan adalah duplikat (toleransi 0,5 detik).
                        if (resumeSample > 0 && TinyRefinePlan.isDuplicate(startMs, endMs, baseMs)) continue
                        val text = HallucinationFilter.clean(piece.text)
                        if (text.isBlank()) continue
                        for (sentence in merger.add(text, startMs, endMs, piece.sure)) {
                            saveSentence(sentence.startMs, sentence.endMs, sentence.text, sentence.doubts, sentence.wordTimes)
                        }
                    }
                }
                val pos = resumeSample + (engine.filePositionSec().coerceAtLeast(0f) * SAMPLE_RATE).toLong()
                processedPos = maxOf(processedPos, minOf(pos, fedPos))
            }

            suspend fun startTiny(language: TinyLanguage) {
                val terms = runCatching { db.termDao().getAll().joinToString(", ") { it.term } }.getOrDefault("")
                val engine = TinyAsrEngine(container.tinyModelStore(language), WorkPower.heavyThreads)
                engine.fileStart(rec.title, terms)
                tiny = engine
                ProcessLog.log("impor", "id=$id TinyASR bahasa=${language.id} (pilihan $tinySelection)")
            }

            // Mode Otomatis: tahan umpan awal (maks 10 detik) untuk tinylid,
            // lalu bahasa dikunci dan umpan ditahan diumpankan utuh.
            val headBuf = ShortArray(TINY_HEAD_SAMPLES)
            var headFill = 0
            val tinyBuf = ShortArray(TINY_BLOCK_SAMPLES)
            var tinyFill = 0

            suspend fun pushTiny(buf: ShortArray, offset: Int, n: Int) {
                var off = offset
                var left = n
                while (left > 0) {
                    val take = minOf(left, TINY_BLOCK_SAMPLES - tinyFill)
                    System.arraycopy(buf, off, tinyBuf, tinyFill, take)
                    tinyFill += take
                    off += take
                    left -= take
                    if (tinyFill == TINY_BLOCK_SAMPLES) {
                        tiny?.filePush(tinyBuf, tinyFill)
                        tinyFill = 0
                        drainTiny()
                    }
                }
            }

            suspend fun decideTinyLanguage() {
                if (tinyDecided) return
                tinyDecided = true
                // Dilanjutkan: bahasa yang sudah dipakai di awal rekaman, bukan dideteksi ulang dari tengah.
                val language = RecordingLanguage.get(this, id)
                    ?: detectTinyLanguage(headBuf, headFill).also { RecordingLanguage.save(this, id, it) }
                startTiny(language)
                if (headFill > 0) pushTiny(headBuf, 0, headFill)
                headFill = 0
            }

            suspend fun feedTiny(buf: ShortArray, offset: Int, n: Int) {
                if (tinyDecided) {
                    pushTiny(buf, offset, n)
                    return
                }
                var off = offset
                var left = n
                while (left > 0 && !tinyDecided) {
                    val take = minOf(left, TINY_HEAD_SAMPLES - headFill)
                    System.arraycopy(buf, off, headBuf, headFill, take)
                    headFill += take
                    off += take
                    left -= take
                    if (headFill == TINY_HEAD_SAMPLES) decideTinyLanguage()
                }
                if (left > 0) pushTiny(buf, off, left)
            }

            if (engineId == ImportEnginePlan.TINYASR) {
                // Bahasa mengikuti pilihan TinyASR di Pengaturan; model diunduh
                // saat dipakai bila belum ada, dengan pemberitahuan yang jelas.
                try {
                    withContext(Dispatchers.IO) {
                        val needsDownload = if (TinyCatalog.isAuto(tinySelection)) {
                            !container.tinyLidStore.isInstalled() ||
                                TinyCatalog.autoCandidates.any { !container.tinyModelStore(it).isInstalled() }
                        } else {
                            !container.tinyModelStore(TinyLanguage.fromId(tinySelection)).isInstalled()
                        }
                        if (needsDownload) {
                            notify(buildNotification(getString(R.string.import_tiny_downloading), -1, id))
                            ProcessLog.log("impor", "id=$id mengunduh model TinyASR untuk pilihan bahasa $tinySelection")
                            container.downloadTinySelection(tinySelection)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    modelMissing = true
                    throw IllegalStateException(
                        getString(R.string.import_error_tiny_model, t.message ?: t.javaClass.simpleName),
                    )
                }
                // Beri tempat: model live Sherpa (±340 MB) tidak perlu ikut dimuat.
                LiveModel.release("Impor TinyASR")
                if (tinyDecided) {
                    withContext(Dispatchers.IO) { startTiny(TinyLanguage.fromId(tinySelection)) }
                }
            } else {
                asr = withContext(Dispatchers.IO) { StreamingAsr(store.dir) }
            }
            val engine = asr

            // Umpankan ke ASR per 100 ms (Sherpa) / per 1 detik (TinyASR),
            // apa pun ukuran blok dekoder.
            val asrBuf = ShortArray(ASR_BLOCK_SAMPLES)
            var asrFill = 0
            suspend fun feed(buf: ShortArray, offset: Int, n: Int) {
                fedPos += n
                if (engineId == ImportEnginePlan.TINYASR) {
                    feedTiny(buf, offset, n)
                    return
                }
                var off = offset
                var left = n
                while (left > 0) {
                    val take = minOf(left, ASR_BLOCK_SAMPLES - asrFill)
                    System.arraycopy(buf, off, asrBuf, asrFill, take)
                    asrFill += take
                    off += take
                    left -= take
                    if (asrFill == ASR_BLOCK_SAMPLES) {
                        save(engine!!.accept(asrBuf, asrFill))
                        asrFill = 0
                    }
                }
                processedPos = fedPos
            }
            suspend fun flushFeed() {
                if (engineId == ImportEnginePlan.TINYASR) {
                    decideTinyLanguage()
                    if (tinyFill > 0) {
                        tiny?.filePush(tinyBuf, tinyFill)
                        tinyFill = 0
                        drainTiny()
                    }
                    return
                }
                if (asrFill > 0) {
                    save(engine!!.accept(asrBuf, asrFill))
                    asrFill = 0
                }
            }

            // ---- bagian yang sudah terdekode di WAV: transkripsi saja, dari titik lanjut segmen
            if (decodedSamples > resumeSample) {
                report(JobStage.TRANSCRIBING)
                java.io.RandomAccessFile(wavFile, "r").use { raf ->
                    val buf = ShortArray(ASR_BLOCK_SAMPLES)
                    val bytes = ByteArray(ASR_BLOCK_SAMPLES * 2)
                    var pos = resumeSample
                    raf.seek(WAV_HEADER + pos * 2)
                    while (pos < decodedSamples) {
                        yieldIfRecording()
                        if (!ctx.isActive || isCancelled(id)) break
                        val n = minOf(ASR_BLOCK_SAMPLES.toLong(), decodedSamples - pos).toInt()
                        raf.readFully(bytes, 0, n * 2)
                        java.nio.ByteBuffer.wrap(bytes, 0, n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                            .asShortBuffer().get(buf, 0, n)
                        feed(buf, 0, n)
                        pos += n
                        report(JobStage.TRANSCRIBING)
                    }
                }
                if (!ctx.isActive || isCancelled(id)) throw CancellationException("dihentikan")
            }

            // ---- sisa sumber: dekode sambil menulis WAV (append) dan mentranskrip
            if (source != null) {
                report(JobStage.DECODING)
                val w = WavWriter(wavFile, append = decodedSamples > 0)
                var sincePatch = 0L
                try {
                    AudioFileDecoder(this).decode(
                        uri = Uri.parse(source),
                        startSample = decodedSamples,
                        isActive = { ctx.isActive && !isCancelled(id) },
                        onProgress = { /* persen kartu dari posisi ASR di report(), bukan persen dekode terpisah */ },
                    ) { buf, n ->
                        yieldIfRecording()
                        w.write(buf, n)
                        feed(buf, 0, n)
                        sincePatch += n
                        if (sincePatch >= PATCH_EVERY_SAMPLES) {
                            w.patchHeader()
                            sincePatch = 0
                        }
                        report(JobStage.DECODING)
                    }
                } finally {
                    val d = w.durationMs
                    runCatching { w.close() }
                    if (d > 0) dao.getById(id)?.let { dao.update(it.copy(durationMs = d)) }
                }
                if (!ctx.isActive || isCancelled(id)) throw CancellationException("dekode dihentikan")
                // Dekode utuh: sumber tidak diperlukan lagi; resume berikutnya cukup dari WAV.
                PendingJobs.setImportSource(this, id, null)
                ProcessLog.log("impor", "id=$id dekode selesai, terumpan=$fedPos sampel")
            }

            flushFeed()
            if (ctx.isActive && !isCancelled(id)) {
                if (engineId == ImportEnginePlan.TINYASR) {
                    tiny?.fileFinish()
                    drainTiny()
                    // Kalimat terakhir yang belum bertanda akhir tetap disimpan.
                    merger.flush()?.let { saveSentence(it.startMs, it.endMs, it.text, it.doubts, it.wordTimes) }
                    processedPos = fedPos
                } else {
                    save(engine!!.finish())
                }
                success = true
                report(JobStage.TRANSCRIBING)
            }
            if (!success && !isCancelled(id)) throw CancellationException("dihentikan sistem")
        } catch (e: CancellationException) {
            // Dihentikan sistem (bukan Batal): tetap tercatat untuk dilanjutkan.
        } catch (e: UnsupportedAudioException) {
            error = e.message
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        } finally {
            follower?.stop()
            if (heldHeavy) WorkPower.releaseHeavy()
            val userCancelled = isCancelled(id)
            val end = JobEnd.of(success = success, userCancelled = userCancelled, discardRequested = false, failed = error != null)
            when {
                end == JobEnd.SUCCESS -> {
                    PendingJobs.discard(this, id, JobKind.TRANSCRIBE)
                    RecordingLanguage.clear(this, id)
                }
                // Model belum bisa diunduh (mis. offline): tetap tercatat, dicoba lagi saat aplikasi dibuka.
                modelMissing && !userCancelled -> Unit
                !end.autoResume -> PendingJobs.remove(this, id, JobKind.TRANSCRIBE)
            }
            ProcessLog.log("impor", "id=$id berakhir: $end, segmen baru=$newSegments, galat=${error ?: "-"}")
            if (success && engineId == ImportEnginePlan.TINYASR) {
                // Penanda sumber transkrip yang sama dengan Rapikan cepat:
                // hasil impor TinyASR bisa dibedakan dari Whisper di Detail,
                // dan Rapikan Whisper boleh menimpanya untuk hasil akhir.
                getSharedPreferences(SOURCE_PREFS, MODE_PRIVATE).edit()
                    .putString(id.toString(), ImportEnginePlan.TINYASR).apply()
            }
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { asr?.close() }
                tiny?.let {
                    runCatching { it.fileFree() }
                    runCatching { it.close() }
                }
                val total = db.segmentDao().getAll(id).size
                db.recordingDao().getById(id)?.let { r ->
                    val status = when {
                        success -> RecordingStatus.SELESAI
                        error != null && total == 0 -> RecordingStatus.GAGAL
                        else -> RecordingStatus.TERHENTI
                    }
                    val note = when {
                        error != null -> error
                        success && total == 0 -> getString(R.string.import_no_speech)
                        else -> null
                    }
                    db.recordingDao().update(r.copy(status = status.name, error = note))
                }
                cancelled.remove(id)
                ImportController.clear(id)
                if (success && total > 0) {
                    follower?.join()
                    // Sudah pernah dilabeli: jangan timpa nama yang diberikan pengguna.
                    val labeled = db.segmentDao().getAll(id).any { it.speaker != null }
                    if (!labeled && !db.trashDao().contains(id)) {
                        SpeakerFollower.finishLabels(this@ImportService, id)
                    }
                }
            }
        }
    }

    /**
     * Mode Otomatis untuk impor: tinylid mendengar umpan awal (percobaan
     * 4/6/8/10 detik, ambang sama dengan live/Rapikan), lalu bahasa dikunci.
     * Ragu/tidak ada ucapan = bahasa manual terakhir.
     */
    private fun detectTinyLanguage(head: ShortArray, n: Int): TinyLanguage {
        val fallback = TinyLanguage.fromId(container.settings.tinyLastManualLanguage)
        if (n < SAMPLE_RATE) return fallback
        val vadPath = TinyCatalog.autoCandidates.firstOrNull()
            ?.let { java.io.File(container.tinyModelStore(it).dir, TinyModelStore.VAD).path }
            ?: return fallback
        val lid = try {
            TinyLidEngine(container.tinyLidStore, vadPath)
        } catch (t: Throwable) {
            ProcessLog.log("impor", "tinylid gagal dimuat (${t.message}), pakai ${fallback.id}")
            return fallback
        }
        lid.use {
            for (sec in intArrayOf(4, 6, 8, 10)) {
                val take = minOf(sec * SAMPLE_RATE, n)
                val hit = it.detect(head, take, TinyCatalog.autoCandidateIds)
                ProcessLog.log(
                    "impor",
                    "tinylid ${take * 1000 / SAMPLE_RATE} ms -> " +
                        (hit?.let { h -> "${h.first} p=${"%.2f".format(h.second)}" } ?: "tidak ada ucapan"),
                )
                if (hit != null && hit.second >= TINY_DETECT_MIN_PROBABILITY) {
                    return TinyLanguage.fromId(hit.first)
                }
                if (take >= n) break
            }
        }
        ProcessLog.log("impor", "tinylid ragu/tidak ada ucapan, pakai cadangan ${fallback.id}")
        return fallback
    }

    // ---------------------------------------------------------------- notifikasi & wake lock

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.import_channel_name), NotificationManager.IMPORTANCE_LOW)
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
            .setContentTitle(getString(R.string.import_notif_title))
            .setContentText(title)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
        if (recordingId > 0) {
            val cancel = PendingIntent.getService(
                this, recordingId.toInt(),
                Intent(this, ImportService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, recordingId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(0, getString(R.string.import_cancel), cancel)
        }
        return b.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = WorkPower.newWakeLock(this, "import")
            .apply { acquire(6L * 60 * 60 * 1000) }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    override fun onDestroy() {
        ProcessLog.log("impor", "layanan berhenti (onDestroy), antrean=${pending.get()}")
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "import"
        private const val NOTIF_ID = 1002
        private const val BYTES_PER_MS = 32L // 16 kHz x 2 byte
        private const val ASR_BLOCK_SAMPLES = 1_600 // 100 ms
        private const val PATCH_EVERY_SAMPLES = 16_000L * 30
        private const val WAV_HEADER = 44L
        private const val SAMPLE_RATE = 16_000
        private const val TINY_BLOCK_SAMPLES = 16_000 // umpan file pass per 1 detik
        private const val TINY_HEAD_SAMPLES = 10 * 16_000 // umpan awal ditahan untuk tinylid
        private const val TINY_DETECT_MIN_PROBABILITY = 0.60f
        private const val SOURCE_PREFS = "refine_source"

        const val ACTION_IMPORT = "id.tragulus.kerani.action.IMPORT"
        const val ACTION_CANCEL = "id.tragulus.kerani.action.IMPORT_CANCEL"
        const val ACTION_CONTINUE = "id.tragulus.kerani.action.IMPORT_CONTINUE"
        const val EXTRA_ID = "recording_id"

        fun enqueue(context: Context, uri: Uri) {
            val i = Intent(context, ImportService::class.java)
                .setAction(ACTION_IMPORT)
                .setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData = ClipData.newRawUri("", uri)
            ContextCompat.startForegroundService(context, i)
        }

        /** Notula 0.2.13: lanjutkan transkripsi pertama dari segmen terakhir yang tersimpan. */
        fun continueTranscript(context: Context, recordingId: Long) {
            // Mesin yang tersimpan di extra dipertahankan supaya resume tidak
            // berganti mesin; kosong berarti dipilih ulang dari Pengaturan.
            val extra = PendingJobs.all(context)
                .firstOrNull { it.id == recordingId && it.kind == JobKind.TRANSCRIBE }?.extra ?: ""
            PendingJobs.add(context, recordingId, JobKind.TRANSCRIBE, extra)
            ContextCompat.startForegroundService(
                context,
                Intent(context, ImportService::class.java).setAction(ACTION_CONTINUE).putExtra(EXTRA_ID, recordingId),
            )
        }

        fun cancel(context: Context, recordingId: Long) {
            context.startService(
                Intent(context, ImportService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, recordingId),
            )
        }
    }
}

/**
 * Pemilihan mesin impor: mesin yang tersimpan saat job diantrekan
 * ([storedExtra] di PendingJobs) menang supaya resume tidak berganti mesin;
 * belum tersimpan mengikuti pilihan mesin Pengaturan — TinyASR bawaan,
 * Sherpa hanya bila dipilih eksplisit sebagai tambahan. Murni, diuji JVM.
 */
object ImportEnginePlan {
    const val TINYASR = "tinyasr"
    const val SHERPA = "sherpa"

    fun resolve(storedExtra: String?, liveEngineSetting: String?): String = when {
        storedExtra == TINYASR || storedExtra == SHERPA -> storedExtra
        liveEngineSetting == SHERPA -> SHERPA
        else -> TINYASR
    }
}
