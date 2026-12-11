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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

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
                ImportController.set(id, 0f, JobKind.SPEAKERS)
                queue.trySend(id)
                startWorker()
            }
            ACTION_CANCEL -> cancelled.add(intent.getLongExtra(EXTRA_ID, 0L))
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
        var labeler: SpeakerLabeler? = null
        var error: String? = null
        try {
            val store = container.speakerModels
            check(store.isInstalled()) { getString(R.string.speakers_error_no_model) }
            val audio = rec.audioPath?.let(::File)?.takeIf { it.exists() }
                ?: error(getString(R.string.refine_error_no_audio))
            labeler = withContext(Dispatchers.IO) {
                SpeakerLabeler(store.segmentationFile, store.embeddingFile)
            }
            var lastNotify = 0L
            val result = labeler.run(audio) { p ->
                ImportController.set(id, p * 0.95f, JobKind.SPEAKERS)
                val now = System.nanoTime() / 1_000_000
                if (now - lastNotify >= 1_000) {
                    lastNotify = now
                    notify(buildNotification(rec.title, (p * 100).toInt(), id))
                }
                id !in cancelled
            } ?: return

            val profiles = db.speakerDao().getProfiles().map { it.name to Embeddings.fromBytes(it.embedding) }
            val used = HashSet<String>()
            val names = result.centroids.mapIndexed { i, c ->
                val match = profiles
                    .map { (name, emb) -> name to Embeddings.cosine(emb, c) }
                    .filter { it.second >= SpeakerLabeler.PROFILE_THRESHOLD && it.first !in used }
                    .maxByOrNull { it.second }
                    ?.first
                if (match != null) used += match
                SpeakerName(id, i, match ?: getString(R.string.speaker_default, i + 1), Embeddings.toBytes(c))
            }

            db.withTransaction {
                val dao = db.segmentDao()
                for (s in dao.getAll(id)) {
                    dao.setSpeaker(s.id, SpeakerLabeler.speakerFor(result.spans, s.startMs, s.endMs))
                }
                db.speakerDao().clearNames(id)
                names.forEach { db.speakerDao().upsertName(it) }
            }
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                labeler?.let { runCatching { it.release() } }
                // Notula 0.2.2: pesan galat diberi konteks; galat lama dihapus bila proses kali ini berhasil.
                db.recordingDao().getById(id)?.let { r ->
                    val msg = error?.let { getString(R.string.speakers_failed, it) }
                    if (msg != null || r.error != null) db.recordingDao().update(r.copy(error = msg))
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
            .setContentTitle(getString(R.string.speakers_notif_title))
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
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "notula:speakers")
            .apply { acquire(3L * 60 * 60 * 1000) }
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
