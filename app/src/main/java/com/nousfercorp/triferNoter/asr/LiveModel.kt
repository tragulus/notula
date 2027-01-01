package com.nousfercorp.triferNoter.asr

import android.content.Context
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.nousfercorp.triferNoter.importer.ImportController
import com.nousfercorp.triferNoter.importer.JobKind
import com.nousfercorp.triferNoter.importer.PendingJobs
import com.nousfercorp.triferNoter.recording.Phase
import com.nousfercorp.triferNoter.recording.RecordingController
import com.nousfercorp.triferNoter.util.ProcessLog
import com.nousfercorp.triferNoter.util.WorkPower
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Notula 0.3.5: model live (±340 MB) disiapkan saat Notula tampil dan dipakai lagi oleh rekaman berikutnya.
 * Sebelumnya model dimuat ulang tiap kali tombol rekam ditekan, jadi teks pertama baru muncul puluhan detik kemudian.
 *
 * Satu mesin hanya dipakai satu pekerjaan: [take] mengeluarkannya dari simpanan, [giveBack] mengembalikannya.
 * Memorinya dilepas saat Notula ditinggalkan, memori HP menipis, atau Rapikan butuh tempat.
 */
object LiveModel {
    /** Di bawah sisa memori ini model tidak disiapkan lebih dulu, hanya dimuat saat merekam. */
    private const val MIN_FREE_BYTES = 1_200L * 1024 * 1024

    private const val LATE_RELEASE_SEC = 120L

    private val lock = Any()
    private val worker = Executors.newSingleThreadScheduledExecutor { r -> Thread({ WorkPower.boostCurrentThread(); r.run() }, "model-live").apply { isDaemon = true } }

    private var idle: OnlineRecognizer? = null
    private var inUse = 0

    /** True selama Notula tampil di layar; menentukan apakah mesin yang selesai dipakai disimpan. */
    @Volatile private var keepWarm = false

    /** Siapkan model di latar bila akan berguna. Aman dipanggil berulang. */
    fun preload(context: Context, store: ModelStore) {
        keepWarm = true
        val app = context.applicationContext
        worker.execute {
            synchronized(lock) {
                // Impor yang belum selesai (termasuk yang akan dilanjutkan otomatis) juga menahan preload:
                // dulu preload kalah balap dengan resume impor, model ±340 MB dimuat lalu langsung dilepas.
                val busy = inUse > 0 || ImportController.hasAny() ||
                    PendingJobs.all(app).any { it.kind == JobKind.TRANSCRIBE } ||
                    RecordingController.state.value.phase != Phase.IDLE
                if (idle != null || !keepWarm || busy || !store.isInstalled() || !enoughMemory(app)) return@execute
                runCatching { idle = load(store.dir, "disiapkan") }
                    .onFailure { ProcessLog.log("live", "gagal menyiapkan model: ${it.message}") }
            }
        }
    }

    /** Ambil mesin siap pakai, atau muat sekarang. Bila sedang disiapkan, tunggu sampai selesai. */
    fun take(dir: File): OnlineRecognizer = synchronized(lock) {
        val r = idle?.also { idle = null } ?: load(dir, "dimuat")
        inUse++
        r
    }

    fun giveBack(recognizer: OnlineRecognizer) = synchronized(lock) {
        inUse--
        if (keepWarm && idle == null) idle = recognizer else recognizer.release()
    }

    private var lateRelease: ScheduledFuture<*>? = null

    /** Notula ditinggalkan: tunggu sebentar, karena pengguna sering segera kembali. Dipanggil dari thread utama. */
    fun releaseLater() {
        lateRelease?.cancel(false)
        lateRelease = worker.schedule({ release("Kerani tidak tampil") }, LATE_RELEASE_SEC, TimeUnit.SECONDS)
    }

    fun cancelLateRelease() {
        lateRelease?.cancel(false)
        lateRelease = null
    }

    /** Lepaskan memori model yang tidak sedang dipakai. Tidak menahan pemanggil. */
    fun release(reason: String) {
        keepWarm = false
        worker.execute {
            synchronized(lock) {
                // Notula bisa saja sudah tampil lagi sebelum giliran ini tiba.
                if (keepWarm) return@execute
                idle?.let {
                    it.release()
                    idle = null
                    ProcessLog.log("live", "model dilepas: $reason")
                }
            }
        }
    }

    private fun enoughMemory(context: Context): Boolean {
        val info = android.app.ActivityManager.MemoryInfo()
        context.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(info)
        val ok = !info.lowMemory && info.availMem >= MIN_FREE_BYTES
        ProcessLog.log("live", "memori sisa ${info.availMem / 1_000_000} dari ${info.totalMem / 1_000_000} MB" + if (ok) "" else ", model tidak disiapkan")
        return ok
    }

    private fun load(dir: File, how: String): OnlineRecognizer {
        val t0 = SystemClock.elapsedRealtime()
        val files = IndonesianModel.prepare(dir)
        val recognizer = OnlineRecognizer(
            config = OnlineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = StreamingAsr.SAMPLE_RATE, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = File(dir, ModelStore.ENCODER).path,
                        decoder = files.decoder.path,
                        joiner = files.joiner.path,
                    ),
                    tokens = File(dir, ModelStore.TOKENS).path,
                    numThreads = WorkPower.heavyThreads,
                    provider = "cpu",
                ),
                enableEndpoint = false, // endpoint ditangani oleh EndpointPolicy
                decodingMethod = "greedy_search",
            ),
        )
        ProcessLog.log("live", "model $how ${SystemClock.elapsedRealtime() - t0} ms, ${files.decoder.name}, ${files.joiner.name}")
        return recognizer
    }
}
