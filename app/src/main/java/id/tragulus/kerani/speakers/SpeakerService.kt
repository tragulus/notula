package id.tragulus.kerani.speakers

import id.tragulus.kerani.asr.HallucinationFilter
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import id.tragulus.kerani.MainActivity
import id.tragulus.kerani.KeraniApp
import id.tragulus.kerani.R
import id.tragulus.kerani.data.db.SpeakerName
import id.tragulus.kerani.importer.ImportController
import id.tragulus.kerani.importer.JobKind
import id.tragulus.kerani.importer.PendingJobs
import id.tragulus.kerani.util.WorkPower
import id.tragulus.kerani.util.ProcessLog
import id.tragulus.kerani.importer.JobEnd
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlinx.coroutines.CancellationException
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
    private val queued = ConcurrentHashMap.newKeySet<Long>()
    private var workerStarted = false
    private var wakeLock: PowerManager.WakeLock? = null

    private val container get() = (application as KeraniApp).container
    private val db get() = container.database

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_LABEL -> {
                val id = intent.getLongExtra(EXTRA_ID, 0L)
                createChannel()
                // Notula 0.2.11: startForeground selalu dipanggil dulu (wajib setelah startForegroundService).
                val started = runCatching {
                    ServiceCompat.startForeground(
                        this, NOTIF_ID, buildNotification(getString(R.string.speakers_notif_preparing), -1, 0L),
                        WorkPower.processingServiceType(),
                    )
                }.isSuccess
                val stale = (flags and START_FLAG_REDELIVERY) != 0 && !PendingJobs.contains(this, id, JobKind.SPEAKERS)
                ProcessLog.log(
                    "pembicara",
                    "onStartCommand id=$id ulang=${(flags and START_FLAG_REDELIVERY) != 0} fg=$started basi=$stale " +
                        "ganda=${id in queued}; ${ProcessLog.briefState(this)}",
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
                // Kartu kemajuan dimulai dari titik simpan (pemetaan sama dengan laporan kemajuan di bawah).
                val saved = PendingJobs.savedFraction(this, id, JobKind.SPEAKERS)
                if (saved > 0f) ProcessLog.log("pembicara", "id=$id ada titik simpan ${(saved * 100).toInt()}%")
                ImportController.begin(id, JobKind.SPEAKERS, if (saved > 0f) 0.01f + saved * 0.94f else 0f)
                queue.trySend(id)
                startWorker()
                return START_REDELIVER_INTENT
            }
            ACTION_CANCEL -> {
                // Notula 0.2.5: Batal selalu membersihkan kartu kemajuan, juga bila tidak ada proses yang hidup.
                val id = intent.getLongExtra(EXTRA_ID, 0L)
                cancelled.add(id)
                ProcessLog.log("pembicara", "Batal id=$id")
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

    private suspend fun process(id: Long) {
        val rec = db.recordingDao().getById(id)
        if (rec == null || db.trashDao().contains(id)) {
            PendingJobs.discard(this, id, JobKind.SPEAKERS)
            ImportController.clear(id)
            return
        }
        var error: String? = null
        // Notula 0.2.4: galat lama dihapus begitu proses baru mulai, agar tidak tampil berdampingan dengan kemajuan.
        withContext(Dispatchers.IO) {
            if (rec.error != null) db.recordingDao().update(rec.copy(error = null))
        }
        ImportController.set(id, 0.01f, JobKind.SPEAKERS)
        var keepForResume = false
        var heldHeavy = false
        var success = false
        try {
            // Notula 0.2.11: tunggu giliran bila Rapikan sedang berjalan.
            heldHeavy = WorkPower.acquireHeavy(
                onWaiting = { notify(buildNotification(getString(R.string.job_waiting_other), -1, id)) },
                cancelled = { id in cancelled || ImportController.isCancelled(id) },
            )
            if (!heldHeavy) return
            val store = container.speakerModels
            check(store.isInstalled()) { getString(R.string.speakers_error_no_model) }
            val audio = rec.audioPath?.let(::File)?.takeIf { it.exists() }
                ?: error(getString(R.string.refine_error_no_audio))

            // Kerja native tidak bisa diputus di tengah, jadi dijalankan di utas sendiri. Coroutine ini hanya
            // menunggu, sehingga Batal dan batas waktu langsung berlaku; hasil utas yang ditinggal dibuang.
            val lastProgressAt = AtomicLong(SystemClock.uptimeMillis())
            val abandoned = AtomicBoolean(false)
            val outcome = CompletableDeferred<Result<LabelResult?>>()
            var lastNotify = 0L
            var lastLog = SystemClock.elapsedRealtime()
            val sleepWatch = ProcessLog.SleepWatch("pembicara")
            ProcessLog.log("pembicara", "proses id=$id mulai, utas=${WorkPower.heavyThreads}")
            thread(name = "notula-speakers-$id", isDaemon = true) {
                // Notula 0.2.8: prioritas tinggi supaya tetap cepat saat aplikasi di latar (utas native mewarisinya).
                WorkPower.boostCurrentThread()
                var labeler: SpeakerLabeler? = null
                val r = runCatching {
                    // Notula 0.2.11: lanjutkan dari jendela terakhir yang selesai bila proses sebelumnya terputus, atau dari
                    // hasil yang sudah dikerjakan sambil transkripsi (SpeakerFollower).
                    kotlinx.coroutines.runBlocking { SpeakerFollower.stopAndWait(id) }
                    val saved = SpeakerCheckpoint.load(this@SpeakerService, id, audio)
                    val shift = saved?.shift ?: SpeakerLabeler.WINDOW_SHIFT_RATIO
                    if (saved != null) ProcessLog.log("pembicara", "id=$id melanjutkan dari ${(saved.fraction * 100).toInt()}%")
                    labeler = SpeakerLabeler(
                        store.segmentationFile,
                        store.embeddingFile,
                        threads = WorkPower.heavyThreads,
                        windowShiftRatio = shift,
                    )
                    lastProgressAt.set(SystemClock.uptimeMillis())
                    var state = saved?.state
                    val labels = labeler!!.run(
                        audio,
                        resume = saved?.state,
                        onWindow = { st ->
                            state = st
                            if (!abandoned.get()) SpeakerCheckpoint.save(this@SpeakerService, id, audio, shift, st)
                        },
                    ) { p ->
                        if (abandoned.get() || id in cancelled || ImportController.isCancelled(id)) return@run false
                        // Notula 0.3.5: beri jalan untuk rekaman yang sedang berjalan.
                        kotlinx.coroutines.runBlocking {
                            WorkPower.yieldToRecording(
                                onWaiting = {
                                    ProcessLog.log("pembicara", "id=$id dijeda selama merekam")
                                    notify(buildNotification(getString(R.string.job_paused_recording), -1, id))
                                },
                                onTick = { lastProgressAt.set(SystemClock.uptimeMillis()) },
                                cancelled = { abandoned.get() || id in cancelled || ImportController.isCancelled(id) },
                            )
                        }
                        lastProgressAt.set(SystemClock.uptimeMillis())
                        ImportController.set(id, (0.01f + p * 0.94f).coerceAtMost(0.95f), JobKind.SPEAKERS)
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastLog >= 60_000) {
                            lastLog = now
                            ProcessLog.log("pembicara", "id=$id ${(p * 100).toInt()}%; ${ProcessLog.briefState(this@SpeakerService)}")
                        }
                        if (now - lastNotify >= 1_000) {
                            lastNotify = now
                            notify(buildNotification(rec.title, (p * 100).toInt(), id))
                        }
                        true
                    }
                    if (labels != null && applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                        labeler?.release()
                        labeler = null
                        state?.let { report("$id asli", it) }
                        // Dijalankan ulang atas rekaman yang sudah selesai: bandingkan dengan pemisahan yang lebih halus.
                        if (saved != null && saved.fraction > 0.995f) runCatching {
                            reportFine(id, audio) {
                                lastProgressAt.set(SystemClock.uptimeMillis())
                                check(!abandoned.get() && id !in cancelled && !ImportController.isCancelled(id)) { "dibatalkan" }
                            }
                        }.onFailure { ProcessLog.log("pembicara", "ukur $id halus gagal: ${it.message}") }
                    }
                    labels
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
                sleepWatch.tick()
                // Notula 0.2.12: jam aktif CPU, agar CPU yang tidur saat layar mati tidak dianggap macet.
                if (SystemClock.uptimeMillis() - lastProgressAt.get() > STALL_TIMEOUT_MS) {
                    ProcessLog.log("pembicara", "id=$id tidak maju ${STALL_TIMEOUT_MS / 60_000} menit, dihentikan")
                    abandoned.set(true)
                    error(getString(R.string.speakers_error_stalled, STALL_TIMEOUT_MS / 60_000))
                }
            }
            val res = result ?: return

            // Notula 0.2.10: hanya pembicara yang benar-benar mendapat baris transkrip yang disimpan, dinomori 1..N
            // menurut urutan pertama kali bicara, agar daftar peserta tidak memuat label kosong.
            val stored = db.segmentDao().getAll(id)
            val turns = stored.map { SpeakerTurns.split(it, res.spans) }
            val cut = stored.zip(turns).filter { it.second.size > 1 }
            val segs = turns.flatten().map { it.first }
            val raw = turns.flatten().map { it.first.id to it.second }
            ProcessLog.log("pembicara", "id=$id ${res.summary}; ${cut.size} dari ${stored.size} segmen dipotong di pergantian suara")
            val used = segs.zip(raw).filter { (s, r) -> r.second != null && s.text.isNotBlank() }
                .sortedBy { it.first.startMs }.map { it.second.second!! }.distinct()
            val renum = used.withIndex().associate { (i, old) -> old to i }

            val profiles = db.speakerDao().getProfiles().map { it.name to Embeddings.fromBytes(it.embedding) }
            // Transkrip yang dilabeli ulang (mis. sesudah Rapikan) mempertahankan nama yang sudah diberikan pengguna.
            val given = db.speakerDao().getNames(id)
                .mapNotNull { n -> n.embedding?.let { n.name to Embeddings.fromBytes(it) } }
            val kept = SpeakerNames.keep(given, used.map { res.centroids[it] })
            val taken = kept.filterNotNullTo(HashSet())
            val names = used.mapIndexed { i, old ->
                val c = res.centroids[old]
                val match = kept[i] ?: profiles
                    .map { (name, emb) -> name to Embeddings.cosine(emb, c) }
                    .filter { it.second >= SpeakerLabeler.PROFILE_THRESHOLD && it.first !in taken }
                    .maxByOrNull { it.second }
                    ?.first
                if (match != null) taken += match
                SpeakerName(id, i, match ?: getString(R.string.speaker_default, i + 1), Embeddings.toBytes(c))
            }

            // "Terima kasih." di bagian tanpa suara orang adalah karangan mesin; suntingan pengguna tidak disentuh.
            val invented = segs.zip(raw)
                .filter { (s, r) -> res.spans.isNotEmpty() && r.second == null && !s.edited && HallucinationFilter.isOnlyThanks(s.text) }
                .map { it.first.id }
            if (invented.isNotEmpty()) ProcessLog.log("pembicara", "id=$id ${invented.size} teks karangan di bagian tanpa suara orang dibuang")

            db.withTransaction {
                val dao = db.segmentDao()
                invented.chunked(500).forEach { dao.deleteIds(it) }
                // Potongan pertama memakai id segmen asalnya, sisanya baru.
                for (t in turns) for ((i, p) in t.withIndex()) {
                    val sp = p.second?.let { renum[it] }
                    when {
                        t.size == 1 -> dao.setSpeaker(p.first.id, sp)
                        i == 0 -> dao.update(p.first.copy(speaker = sp))
                        else -> dao.insert(p.first.copy(speaker = sp))
                    }
                }
                db.speakerDao().clearNames(id)
                names.forEach { db.speakerDao().upsertName(it) }
            }
            success = true
        } catch (e: CancellationException) {
            // Dihentikan sistem (bukan Batal): simpan untuk dilanjutkan.
            keepForResume = !(id in cancelled || ImportController.isCancelled(id))
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        } finally {
            ProcessLog.log("pembicara", "proses id=$id selesai: lanjutNanti=$keepForResume galat=${error ?: "-"}")
            if (heldHeavy) WorkPower.releaseHeavy()
            // Notula 0.2.13: titik simpan hanya dihapus bila berhasil atau pengguna memilih buang kemajuan.
            val end = JobEnd.of(
                success = success,
                userCancelled = id in cancelled || ImportController.isCancelled(id),
                discardRequested = PendingJobs.takeDiscardRequest(this@SpeakerService, id, JobKind.SPEAKERS),
                failed = error != null,
            )
            when {
                // Hasil hitungannya disimpan, supaya transkrip yang diganti Rapikan bisa langsung dilabeli lagi.
                end == JobEnd.SUCCESS -> PendingJobs.remove(this@SpeakerService, id, JobKind.SPEAKERS)
                !end.keepCheckpoint -> PendingJobs.discard(this@SpeakerService, id, JobKind.SPEAKERS)
                !end.autoResume -> PendingJobs.remove(this@SpeakerService, id, JobKind.SPEAKERS)
            }
            ProcessLog.log("pembicara", "id=$id berakhir: $end, titik simpan ${if (end.keepCheckpoint || end == JobEnd.SUCCESS) "disimpan" else "dihapus"}")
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

    private fun report(name: String, st: LabelerState) =
        VoiceReport.lines(name, st).forEach { ProcessLog.log("pembicara", it) }

    /** Hanya APK uji: 15 menit pertama dengan pemisahan suara yang jauh lebih teliti di dalam tiap jendela. */
    private fun reportFine(id: Long, audio: File, tick: () -> Unit) {
        val store = (application as KeraniApp).container.speakerModels
        val l = SpeakerLabeler(store.segmentationFile, store.embeddingFile, WorkPower.heavyThreads, clusterThreshold = 0.5f)
        try {
            var st: LabelerState? = null
            repeat(5) { if (SpeakerLabeler.windowReady(audio, st)) st = l.advance(audio, st, tick) }
            st?.let { report("$id halus", it) }
        } finally {
            l.release()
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
        wakeLock = WorkPower.newWakeLock(this, "speakers")
            .apply { acquire(6L * 60 * 60 * 1000) }
        ProcessLog.log("pembicara", "wake lock dipegang (${WorkPower.wakeLockTag("speakers")})")
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) ProcessLog.log("pembicara", "wake lock dilepas")
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        ProcessLog.log("pembicara", "aplikasi diusap dari daftar terbaru; antrean=${pending.get()}")
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        ProcessLog.log("pembicara", "layanan berhenti (onDestroy), antrean=${pending.get()}")
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "speakers"
        private const val NOTIF_ID = 1004
        /** Proses dianggap macet bila tidak ada kemajuan selama ini. */
        private const val STALL_TIMEOUT_MS = 15L * 60 * 1000
        const val ACTION_LABEL = "id.tragulus.kerani.action.SPEAKERS"
        const val ACTION_CANCEL = "id.tragulus.kerani.action.SPEAKERS_CANCEL"
        const val EXTRA_ID = "recording_id"

        fun enqueue(context: Context, recordingId: Long) {
            PendingJobs.add(context, recordingId, JobKind.SPEAKERS)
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
