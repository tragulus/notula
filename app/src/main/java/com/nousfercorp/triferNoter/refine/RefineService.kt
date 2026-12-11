package com.nousfercorp.triferNoter.refine

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import android.os.SystemClock
import com.nousfercorp.triferNoter.glossary.Glossary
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
import com.nousfercorp.triferNoter.MainActivity
import com.nousfercorp.triferNoter.NoterApp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.asr.ChunkPlanner
import com.nousfercorp.triferNoter.asr.HallucinationFilter
import com.nousfercorp.triferNoter.asr.WhisperEngine
import com.nousfercorp.triferNoter.asr.WhisperSupport
import com.nousfercorp.triferNoter.data.db.RecordingStatus
import com.nousfercorp.triferNoter.data.db.Segment
import com.nousfercorp.triferNoter.importer.ImportController
import com.nousfercorp.triferNoter.importer.JobKind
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
    private var workerStarted = false
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile private var engine: WhisperEngine? = null

    /** Notula 0.2.8: Whisper dijalankan di satu utas khusus berprioritas tinggi (tetap cepat saat di latar). */
    private val whisperDispatcher = com.nousfercorp.triferNoter.util.WorkPower.heavyDispatcher("notula-whisper")

    private val container get() = (application as NoterApp).container
    private val db get() = container.database

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REFINE -> {
                val id = intent.getLongExtra(EXTRA_ID, 0L)
                intent.getStringExtra(EXTRA_PROMPT_MODE)?.let { m ->
                    runCatching { PromptMode.valueOf(m) }.getOrNull()?.let { promptModes[id] = it }
                }
                if (id <= 0) {
                    if (pending.get() == 0) stopSelf()
                    return START_NOT_STICKY
                }
                pending.incrementAndGet()
                createChannel()
                ServiceCompat.startForeground(
                    this, NOTIF_ID, buildNotification(getString(R.string.refine_notif_preparing), -1, 0L),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
                acquireWakeLock()
                ImportController.begin(id, JobKind.REFINE)
                queue.trySend(id)
                startWorker()
            }
            ACTION_CANCEL -> {
                val id = intent.getLongExtra(EXTRA_ID, 0L)
                cancelled.add(id)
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

        // Notula 0.2.6: penjaga. Batal dari UI (tanpa menunggu intent) dan proses yang tidak maju selama
        // STALL_TIMEOUT_MS menghentikan whisper lewat abort, lalu memberi pesan yang jelas.
        val lastProgressAt = AtomicLong(SystemClock.elapsedRealtime())
        val stalled = AtomicBoolean(false)
        val watchdog = scope.launch {
            while (isActive) {
                delay(1_000)
                if (ImportController.isCancelled(id)) cancelled.add(id)
                if (SystemClock.elapsedRealtime() - lastProgressAt.get() > STALL_TIMEOUT_MS) {
                    stalled.set(true)
                    cancelled.add(id)
                }
                if (id in cancelled) {
                    engine?.abort()
                    break
                }
            }
        }
        try {
            check(WhisperSupport.isSupported) { getString(R.string.refine_error_unsupported) }
            val store = container.whisperModel
            check(store.isInstalled()) { getString(R.string.refine_error_no_model) }
            val audio = rec.audioPath?.let(::File)?.takeIf { it.exists() }
                ?: error(getString(R.string.refine_error_no_audio))

            dao.update(rec.copy(status = RecordingStatus.MERAPIKAN.name, error = null))
            ImportController.set(id, 0f, JobKind.REFINE)

            val frameDb = withContext(Dispatchers.IO) { ChunkPlanner.frameDbFromWav(audio) }
            val mask = ChunkPlanner.speechMask(frameDb)
            val chunks = ChunkPlanner.plan(frameDb, maxChunkSec = MAX_CHUNK_SEC)
            val whisper = withContext(Dispatchers.IO) { WhisperEngine(store.modelFile.path) }
            engine = whisper
            lastProgressAt.set(SystemClock.elapsedRealtime())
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
            var lastNotify = 0L
            RandomAccessFile(audio, "r").use { raf ->
                for ((i, c) in chunks.withIndex()) {
                    if (!ctx.isActive || id in cancelled) {
                        abortedByUser = true
                        break
                    }
                    val startSample = ChunkPlanner.framesToSamples(c.startFrame)
                    val n = ChunkPlanner.framesToSamples(c.endFrame) - startSample

                    // Whisper kadang melewatkan kalimat (awal, tengah, atau akhir) pada jendela berisi beberapa
                    // kalimat. Setelah satu potongan diproses, cari suara yang belum punya segmen (dari energi
                    // audio) dan proses ulang celahnya sebagai potongan kecil.
                    val covered = ArrayList<LongRange>()
                    val chunkMs = startSample * 1000L / 16_000
                    val prompt = RefinePrompt.build(live, chunkMs, chunkMs + n * 1000L / 16_000, mode)
                    // Notula 0.2.8: potongan yang praktis senyap dilewati (Whisper hanya berhalusinasi di sana).
                    val hasSpeech = ChunkPlanner.countSpeechFrames(mask, c.startFrame, c.endFrame) >= MIN_SPEECH_FRAMES
                    if (hasSpeech) runRange(raf, whisper, id, mask, startSample, startSample + n, covered, fresh, "chunk ${i + 1}/${chunks.size}", prompt, liveSpans)
                    lastProgressAt.set(SystemClock.elapsedRealtime())
                    val tried = HashSet<Pair<Int, Int>>()
                    for (pass in 1..(if (hasSpeech) MAX_GAP_PASSES else 0)) {
                        if (id in cancelled) break
                        val gaps = ChunkPlanner.findGaps(mask, c.startFrame, c.endFrame, covered)
                            .filter { tried.add(it.startFrame to it.endFrame) }
                        if (gaps.isEmpty()) break
                        for (g in gaps) {
                            if (id in cancelled) break
                            val gs = ChunkPlanner.framesToSamples(g.startFrame)
                            val ge = ChunkPlanner.framesToSamples(g.endFrame)
                            val gMs = gs * 1000L / 16_000
                            val gPrompt = RefinePrompt.build(live, gMs, ge * 1000L / 16_000, mode)
                            runRange(raf, whisper, id, mask, gs, ge, covered, fresh, "celah ${g.startFrame * 0.02f}s", gPrompt, liveSpans)
                            lastProgressAt.set(SystemClock.elapsedRealtime())
                        }
                    }
                    if (id in cancelled) abortedByUser = true
                    if (abortedByUser) break
                    val p = (i + 1).toFloat() / chunks.size
                    ImportController.set(id, p, JobKind.REFINE)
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
                } else {
                    container.recordings.replaceTranscript(id, fresh)
                    replaced = true
                }
            }
        } catch (e: CancellationException) {
            abortedByUser = true
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        } finally {
            watchdog.cancel()
            if (stalled.get()) error = getString(R.string.refine_error_stalled, STALL_TIMEOUT_MS / 60_000)
            withContext(NonCancellable + Dispatchers.IO) {
                engine?.let { runCatching { it.close() } }
                engine = null
                dao.getById(id)?.let { r ->
                    // Berhasil: SELESAI. Dibatalkan/gagal: kembali ke status semula, transkrip lama tetap utuh.
                    val status = if (replaced) RecordingStatus.SELESAI.name else prevStatus
                    dao.update(r.copy(status = status, error = if (replaced) null else error))
                }
                cancelled.remove(id)
                ImportController.clear(id)
            }
        }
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
        val audioCtx = minOf(FULL_AUDIO_CTX, (len * 50L / 16_000).toInt() + AUDIO_CTX_MARGIN)
        val segs = withContext(whisperDispatcher) { whisper.transcribe(part, len, audioCtx, prompt) }
        val baseMs = fromSample * 1000L / 16_000
        Log.i(TAG, "$label ${baseMs / 1000.0}s +${len / 16000.0}s -> ${segs.size} segmen")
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
        wakeLock = com.nousfercorp.triferNoter.util.WorkPower.newWakeLock(this, "refine")
            .apply { acquire(10L * 60 * 60 * 1000) }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    override fun onDestroy() {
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

        const val ACTION_REFINE = "com.nousfercorp.triferNoter.action.REFINE"
        const val ACTION_CANCEL = "com.nousfercorp.triferNoter.action.REFINE_CANCEL"
        const val EXTRA_ID = "recording_id"
        const val EXTRA_PROMPT_MODE = "prompt_mode"

        /** Dipilih lewat pengukuran, lihat docs/benchmark.md §6f. */
        val DEFAULT_PROMPT_MODE = PromptMode.NONE

        fun enqueue(context: Context, recordingId: Long, promptMode: PromptMode? = null) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, RefineService::class.java)
                    .setAction(ACTION_REFINE)
                    .putExtra(EXTRA_ID, recordingId)
                    .apply { promptMode?.let { putExtra(EXTRA_PROMPT_MODE, it.name) } },
            )
        }

        fun cancel(context: Context, recordingId: Long) {
            context.startService(
                Intent(context, RefineService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, recordingId),
            )
        }
    }
}
