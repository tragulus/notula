package com.nousfercorp.triferNoter.importer

import com.nousfercorp.triferNoter.glossary.Glossary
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
import com.nousfercorp.triferNoter.MainActivity
import com.nousfercorp.triferNoter.NoterApp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.asr.AsrEvent
import com.nousfercorp.triferNoter.asr.StreamingAsr
import com.nousfercorp.triferNoter.audio.AudioFileDecoder
import com.nousfercorp.triferNoter.audio.UnsupportedAudioException
import com.nousfercorp.triferNoter.audio.WavWriter
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.data.db.RecordingStatus
import com.nousfercorp.triferNoter.data.db.Segment
import com.nousfercorp.triferNoter.recording.RecordingLimits
import com.nousfercorp.triferNoter.util.ProcessLog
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
 * Mengimpor berkas audio: dekode ke 16 kHz mono, simpan sebagai WAV (untuk diputar ulang), lalu transkripsi
 * dengan mesin live yang sama. Berjalan sebagai foreground service (dataSync) agar selamat bila aplikasi ditutup.
 * Beberapa berkas diproses berurutan.
 */
class ImportService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = Channel<Long>(Channel.UNLIMITED)
    private val queued = ConcurrentHashMap.newKeySet<Long>()
    private val pending = AtomicInteger(0)
    private val cancelled = ConcurrentHashMap.newKeySet<Long>()
    private var workerStarted = false
    private var wakeLock: PowerManager.WakeLock? = null

    private val container get() = (application as NoterApp).container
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
                com.nousfercorp.triferNoter.util.WorkPower.processingServiceType(),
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
     * Notula 0.2.13: dua tahap. (1) Bila berkas impor belum selesai didekode, dekode utuh ke WAV (cepat).
     * (2) Transkripsi dari WAV, mulai dari akhir segmen terakhir yang sudah tersimpan. Segmen disimpan satu per
     * satu, jadi bila HP menghentikan Notula di tengah jalan, proses berikutnya melanjutkan dari situ, bukan dari 0.
     */
    private suspend fun process(id: Long) {
        val dao = db.recordingDao()
        // Notula 0.3.4: rekaman yang dibuang sesaat setelah berhenti tidak ditranskripsi lagi.
        if (db.trashDao().contains(id)) { ImportController.clear(id); PendingJobs.remove(this, id, JobKind.TRANSCRIBE); return }
        val rec = dao.getById(id) ?: run { ImportController.clear(id); PendingJobs.discard(this, id, JobKind.TRANSCRIBE); return }
        val ctx = currentCoroutineContext()
        var asr: StreamingAsr? = null
        var error: String? = null
        var success = false
        var newSegments = 0
        var lastNotify = 0L

        try {
            val store = container.modelStore
            if (!store.isInstalled()) throw IllegalStateException(getString(R.string.import_error_no_model))
            dao.update(rec.copy(status = RecordingStatus.MENTRANSKRIP.name, error = null))

            // ---- tahap 1: dekode berkas impor ke WAV
            val source = PendingJobs.importSource(this, id)
            var wav = rec.audioPath?.let(::File)
            if (source != null) {
                wav = decodeToWav(id, Uri.parse(source), rec.title)
                PendingJobs.setImportSource(this, id, null)
                ProcessLog.log("impor", "id=$id dekode selesai")
            }
            val audio = wav?.takeIf { it.exists() } ?: throw IllegalStateException(getString(R.string.refine_error_no_audio))
            if (isCancelled(id)) return

            // ---- tahap 2: transkripsi dari WAV
            val totalSamples = ((audio.length() - WAV_HEADER) / 2).coerceAtLeast(0L)
            val existing = db.segmentDao().getAll(id)
            val startSample = Checkpoints.transcriptResumeSample(existing.map { it.endMs }, totalSamples)
            if (startSample > 0) {
                val f = startSample.toFloat() / totalSamples.coerceAtLeast(1L)
                ImportController.resumed(id, JobKind.TRANSCRIBE, overall(f))
                ProcessLog.log("impor", "id=$id melanjutkan transkripsi dari ${(f * 100).toInt()}% (${existing.size} segmen tersimpan)")
            }
            val glossary = Glossary.load(db)
            val baseMs = startSample * 1000L / SAMPLE_RATE
            asr = withContext(Dispatchers.IO) { StreamingAsr(store.dir) }
            val engine = asr

            suspend fun save(events: List<AsrEvent>) {
                for (e in events) {
                    if (e is AsrEvent.Final) {
                        db.segmentDao().insert(
                            Segment(recordingId = id, startMs = baseMs + e.startMs, endMs = baseMs + e.endMs, text = glossary.apply(e.text)),
                        )
                        newSegments++
                    }
                }
            }

            var lastLog = android.os.SystemClock.elapsedRealtime()
            java.io.RandomAccessFile(audio, "r").use { raf ->
                val buf = ShortArray(ASR_BLOCK_SAMPLES)
                val bytes = ByteArray(ASR_BLOCK_SAMPLES * 2)
                var pos = startSample
                raf.seek(WAV_HEADER + pos * 2)
                while (pos < totalSamples) {
                    // Notula 0.3.5: beri jalan untuk rekaman yang sedang berjalan.
                    com.nousfercorp.triferNoter.util.WorkPower.yieldToRecording(
                        onWaiting = { notify(buildNotification(getString(R.string.job_paused_recording), -1, id)) },
                    ) { isCancelled(id) }
                    if (!ctx.isActive || isCancelled(id)) break
                    val n = minOf(ASR_BLOCK_SAMPLES.toLong(), totalSamples - pos).toInt()
                    raf.readFully(bytes, 0, n * 2)
                    java.nio.ByteBuffer.wrap(bytes, 0, n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(buf, 0, n)
                    save(engine.accept(buf, n))
                    pos += n
                    val f = pos.toFloat() / totalSamples
                    ImportController.set(id, overall(f), JobKind.TRANSCRIBE)
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - lastNotify >= 1_000) {
                        lastNotify = now
                        notify(buildNotification(rec.title, (overall(f) * 100).toInt(), id))
                    }
                    if (now - lastLog >= 60_000) {
                        lastLog = now
                        ProcessLog.log("impor", "id=$id ${(f * 100).toInt()}%; ${ProcessLog.briefState(this)}")
                    }
                }
                if (pos >= totalSamples && ctx.isActive && !isCancelled(id)) {
                    save(engine.finish())
                    success = true
                }
            }
            if (!success && !isCancelled(id)) throw CancellationException("dihentikan sistem")
        } catch (e: CancellationException) {
            // Dihentikan sistem (bukan Batal): tetap tercatat untuk dilanjutkan.
        } catch (e: UnsupportedAudioException) {
            error = e.message
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        } finally {
            val userCancelled = isCancelled(id)
            val end = JobEnd.of(success = success, userCancelled = userCancelled, discardRequested = false, failed = error != null)
            when {
                end == JobEnd.SUCCESS -> PendingJobs.discard(this, id, JobKind.TRANSCRIBE)
                !end.autoResume -> PendingJobs.remove(this, id, JobKind.TRANSCRIBE)
            }
            ProcessLog.log("impor", "id=$id berakhir: $end, segmen baru=$newSegments, galat=${error ?: "-"}")
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { asr?.close() }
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
            }
        }
    }

    /** Dekode utuh berkas impor ke files/recordings/<id>.wav. Kemajuan dekode = 0..5% kartu. */
    private suspend fun decodeToWav(id: Long, uri: Uri, title: String): File {
        val ctx = currentCoroutineContext()
        val dao = db.recordingDao()
        val decoder = AudioFileDecoder(this)
        val info = decoder.probe(uri)
        if (info.durationMs > 0) {
            val need = info.durationMs * BYTES_PER_MS + RecordingLimits.MIN_FREE_BYTES
            if (StatFs(filesDir.absolutePath).availableBytes < need) {
                throw IllegalStateException(getString(R.string.import_error_storage))
            }
            dao.getById(id)?.let { dao.update(it.copy(durationMs = info.durationMs)) }
        }
        val file = File(File(filesDir, "recordings").apply { mkdirs() }, "$id.wav")
        // Dekode ulang selalu dari awal; audionya sama, jadi segmen yang sudah tersimpan tetap berlaku.
        dao.getById(id)?.let { dao.update(it.copy(audioPath = file.absolutePath)) }
        var lastNotify = 0L
        var sincePatch = 0L
        val w = WavWriter(file)
        try {
            decoder.decode(
                uri = uri,
                isActive = { ctx.isActive && !isCancelled(id) },
                onProgress = { p ->
                    ImportController.set(id, p * DECODE_SHARE, JobKind.TRANSCRIBE)
                    val now = System.nanoTime() / 1_000_000
                    if (now - lastNotify >= 1_000) {
                        lastNotify = now
                        notify(buildNotification(title, (p * DECODE_SHARE * 100).toInt(), id))
                    }
                },
            ) { buf, n ->
                w.write(buf, n)
                sincePatch += n
                if (sincePatch >= PATCH_EVERY_SAMPLES) {
                    w.patchHeader()
                    sincePatch = 0
                }
            }
        } finally {
            val d = w.durationMs
            runCatching { w.close() }
            dao.getById(id)?.let { dao.update(it.copy(durationMs = if (d > 0) d else it.durationMs)) }
        }
        if (!ctx.isActive || isCancelled(id)) throw CancellationException("dekode dihentikan")
        return file
    }

    /** Kemajuan transkripsi (0..1) → kemajuan kartu (setelah 5% dekode). */
    private fun overall(f: Float) = DECODE_SHARE + (1f - DECODE_SHARE) * f.coerceIn(0f, 1f)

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
        wakeLock = com.nousfercorp.triferNoter.util.WorkPower.newWakeLock(this, "import")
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
        private const val DECODE_SHARE = 0.05f

        const val ACTION_IMPORT = "com.nousfercorp.triferNoter.action.IMPORT"
        const val ACTION_CANCEL = "com.nousfercorp.triferNoter.action.IMPORT_CANCEL"
        const val ACTION_CONTINUE = "com.nousfercorp.triferNoter.action.IMPORT_CONTINUE"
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
            PendingJobs.add(context, recordingId, JobKind.TRANSCRIBE)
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
