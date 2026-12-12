package com.nousfercorp.triferNoter.speakers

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
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import com.nousfercorp.triferNoter.MainActivity
import com.nousfercorp.triferNoter.NoterApp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.data.db.SpeakerName
import com.nousfercorp.triferNoter.importer.ImportController
import com.nousfercorp.triferNoter.importer.JobKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * Notula: mengenali pembicara (diarisasi) pada rekaman tersimpan, lalu memberi label "Pembicara 1/2/..." pada tiap
 * segmen transkrip. Pembicara yang cocok dengan profil suara tersimpan langsung diberi nama profilnya.
 */
class SpeakerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Channel<Long>(Channel.UNLIMITED)
    private val pending = AtomicInteger(0)
    private val cancelled = ConcurrentHashMap.newKeySet<Long>()
    private var workerStarted = false
    private var wakeLock: PowerManager.WakeLock? = null

    private val container get() = (application as NoterApp).container
    private val db get() = container.database

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_LABEL -> {
                val id = intent.getLongExtra(EXTRA_ID, 0L)
                if (id <= 0) {
                    if (pending.get() == 0) stopSelf()
                    return START_NOT_STICKY
                }
                pending.incrementAndGet()
                createChannel()
                ServiceCompat.startForeground(
                    this, NOTIF_ID, buildNotification(getString(R.string.speakers_notif_preparing), -1, 0L),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
                acquireWakeLock()
                ImportController.begin(id, JobKind.SPEAKERS)
                queue.trySend(id)
                startWorker()
            }
            ACTION_CANCEL -> {
                // Notula 0.2.5: Batal selalu membersihkan kartu kemajuan, juga bila tidak ada proses yang hidup.
                val id = intent.getLongExtra(EXTRA_ID, 0L)
                cancelled.add(id)
                ImportController.clear(id)
                if (pending.get() == 0) {
                    cancelled.remove(id)
                    stopSelf()
                }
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

    private suspend fun process(id: Long) {
        val rec = db.recordingDao().getById(id) ?: run { ImportController.clear(id); return }
        var error: String? = null
        // Notula 0.2.4: galat lama dihapus begitu proses baru mulai, agar tidak tampil berdampingan dengan kemajuan.
        withContext(Dispatchers.IO) {
            if (rec.error != null) db.recordingDao().update(rec.copy(error = null))
        }
        ImportController.set(id, 0.01f, JobKind.SPEAKERS)
        try {
            val store = container.speakerModels
            check(store.isInstalled()) { getString(R.string.speakers_error_no_model) }
            val audio = rec.audioPath?.let(::File)?.takeIf { it.exists() }
                ?: error(getString(R.string.refine_error_no_audio))

            // Kerja native tidak bisa diputus di tengah, jadi dijalankan di utas sendiri. Coroutine ini hanya
            // menunggu, sehingga Batal dan batas waktu langsung berlaku; hasil utas yang ditinggal dibuang.
            val lastProgressAt = AtomicLong(SystemClock.elapsedRealtime())
            val abandoned = AtomicBoolean(false)
            val outcome = CompletableDeferred<Result<LabelResult?>>()
            var lastNotify = 0L
            thread(name = "notula-speakers-$id", isDaemon = true) {
                // Notula 0.2.8: prioritas tinggi supaya tetap cepat saat aplikasi di latar (utas native mewarisinya).
                com.nousfercorp.triferNoter.util.WorkPower.boostCurrentThread()
                var labeler: SpeakerLabeler? = null
                val r = runCatching {
                    labeler = SpeakerLabeler(
                        store.segmentationFile,
                        store.embeddingFile,
                        threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
                        // Notula 0.2.9: rekaman panjang memakai geser jendela 0,5 (separuh jumlah potongan dan sidik
                        // suara, ±2× lebih cepat); rekaman pendek tetap 0,25 yang lebih teliti di pergantian pembicara.
                        windowShiftRatio = SpeakerLabeler.shiftFor(audio),
                    )
                    lastProgressAt.set(SystemClock.elapsedRealtime())
                    labeler!!.run(audio) { p ->
                        if (abandoned.get() || id in cancelled || ImportController.isCancelled(id)) return@run false
                        lastProgressAt.set(SystemClock.elapsedRealtime())
                        ImportController.set(id, (0.01f + p * 0.94f).coerceAtMost(0.95f), JobKind.SPEAKERS)
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastNotify >= 1_000) {
                            lastNotify = now
                            notify(buildNotification(rec.title, (p * 100).toInt(), id))
                        }
                        true
                    }
                }
                labeler?.let { l -> runCatching { l.release() } }
                outcome.complete(r)
            }

            var result: LabelResult? = null
            while (true) {
                val done = withTimeoutOrNull(500) { outcome.await() }
                if (done != null) {
                    result = done.getOrThrow()
                    break
                }
                if (id in cancelled || ImportController.isCancelled(id)) {
                    abandoned.set(true)
                    break
                }
                if (SystemClock.elapsedRealtime() - lastProgressAt.get() > STALL_TIMEOUT_MS) {
                    abandoned.set(true)
                    error(getString(R.string.speakers_error_stalled, STALL_TIMEOUT_MS / 60_000))
                }
            }
            val res = result ?: return

            // Notula 0.2.10: hanya pembicara yang benar-benar mendapat baris transkrip yang disimpan, dinomori 1..N
            // menurut urutan pertama kali bicara, agar daftar peserta tidak memuat label kosong.
            val segs = db.segmentDao().getAll(id)
            val raw = segs.map { s -> s.id to SpeakerLabeler.speakerFor(res.spans, s.startMs, s.endMs) }
            val used = segs.zip(raw).filter { (s, r) -> r.second != null && s.text.isNotBlank() }
                .sortedBy { it.first.startMs }.map { it.second.second!! }.distinct()
            val renum = used.withIndex().associate { (i, old) -> old to i }

            val profiles = db.speakerDao().getProfiles().map { it.name to Embeddings.fromBytes(it.embedding) }
            val taken = HashSet<String>()
            val names = used.mapIndexed { i, old ->
                val c = res.centroids[old]
                val match = profiles
                    .map { (name, emb) -> name to Embeddings.cosine(emb, c) }
                    .filter { it.second >= SpeakerLabeler.PROFILE_THRESHOLD && it.first !in taken }
                    .maxByOrNull { it.second }
                    ?.first
                if (match != null) taken += match
                SpeakerName(id, i, match ?: getString(R.string.speaker_default, i + 1), Embeddings.toBytes(c))
            }

            db.withTransaction {
                val dao = db.segmentDao()
                for ((segId, sp) in raw) dao.setSpeaker(segId, sp?.let { renum[it] })
                db.speakerDao().clearNames(id)
                names.forEach { db.speakerDao().upsertName(it) }
            }
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                error?.let { msg ->
                    db.recordingDao().getById(id)?.let { r ->
                        db.recordingDao().update(r.copy(error = getString(R.string.speakers_failed, msg)))
                    }
                }
                cancelled.remove(id)
                ImportController.clear(id)
            }
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.speakers_channel_name), NotificationManager.IMPORTANCE_LOW)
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
                if (percent >= 0) getString(R.string.notif_title_percent, getString(R.string.speakers_notif_title), percent)
                else getString(R.string.speakers_notif_title),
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
                this, recordingId.toInt() + 200_000,
                Intent(this, SpeakerService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, recordingId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(0, getString(R.string.import_cancel), cancel)
        }
        return b.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = com.nousfercorp.triferNoter.util.WorkPower.newWakeLock(this, "speakers")
            .apply { acquire(6L * 60 * 60 * 1000) }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    override fun onDestroy() {
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "speakers"
        private const val NOTIF_ID = 1004
        /** Proses dianggap macet bila tidak ada kemajuan selama ini. */
        private const val STALL_TIMEOUT_MS = 15L * 60 * 1000
        const val ACTION_LABEL = "com.nousfercorp.triferNoter.action.SPEAKERS"
        const val ACTION_CANCEL = "com.nousfercorp.triferNoter.action.SPEAKERS_CANCEL"
        const val EXTRA_ID = "recording_id"

        fun enqueue(context: Context, recordingId: Long) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, SpeakerService::class.java).setAction(ACTION_LABEL).putExtra(EXTRA_ID, recordingId),
            )
        }

        fun cancel(context: Context, recordingId: Long) {
            context.startService(
                Intent(context, SpeakerService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, recordingId),
            )
        }
    }
}
