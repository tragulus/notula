package com.nousfercorp.triferNoter.util

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.os.Process
import com.nousfercorp.triferNoter.recording.Phase
import com.nousfercorp.triferNoter.recording.RecordingController
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex

/**
 * Notula 0.2.8: menjaga pemrosesan panjang (Rekam, Rapikan, Kenali pembicara, Impor) tetap jalan saat layar mati
 * atau aplikasi di latar.
 *
 * - Wake lock: penghemat daya Huawei/Honor (PowerGenie) menghentikan aplikasi yang memegang wake lock dengan nama
 *   tak dikenal saat layar mati. Nama yang dikecualikan sistem dipakai di HP tersebut (cara yang dianjurkan
 *   dontkillmyapp.com); di HP lain dipakai nama Notula sendiri.
 * - Prioritas utas: utas kerja berat dinaikkan ke prioritas latar depan, supaya tidak tersisih ke inti lambat
 *   ketika aplikasi tidak tampil. Utas native (whisper.cpp, sherpa-onnx) mewarisi prioritas utas pemanggilnya.
 */
object WorkPower {
    private val huaweiLike: Boolean =
        Build.MANUFACTURER.lowercase() in setOf("huawei", "honor") || Build.BRAND.lowercase() in setOf("huawei", "honor")

    fun wakeLockTag(name: String): String = if (huaweiLike) "LocationManagerService" else "notula:$name"

    fun newWakeLock(context: Context, name: String): PowerManager.WakeLock =
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, wakeLockTag(name))
            .apply { setReferenceCounted(false) }

    fun boostCurrentThread() {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND) }
    }

    /** Satu utas khusus berprioritas tinggi untuk mesin yang tidak thread-safe (mis. Whisper). */
    fun heavyDispatcher(name: String): ExecutorCoroutineDispatcher =
        Executors.newSingleThreadExecutor { r ->
            Thread({ boostCurrentThread(); r.run() }, name).apply { isDaemon = true }
        }.asCoroutineDispatcher()

    /**
     * Notula 0.2.11: jenis layanan latar depan untuk proses panjang. Sejak Android 15 jenis dataSync dibatasi 6 jam
     * per 24 jam lalu dihentikan sistem; specialUse (Android 14+) tidak punya batas itu.
     */
    fun processingServiceType(): Int =
        if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC

    /**
     * Notula 0.2.11: jumlah utas untuk mesin berat = jumlah inti di luar gugus paling lambat (maks. 4). Bila satu utas
     * jatuh ke inti lambat, utas lain di whisper.cpp ikut menunggunya di setiap langkah.
     */
    val heavyThreads: Int by lazy {
        val fallback = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        runCatching {
            val freqs = File("/sys/devices/system/cpu").listFiles { f -> f.name.matches(Regex("cpu\\d+")) }.orEmpty()
                .mapNotNull { File(it, "cpufreq/cpuinfo_max_freq").takeIf(File::canRead)?.readText()?.trim()?.toLongOrNull() }
            if (freqs.size < 2) return@runCatching fallback
            val slowest = freqs.min()
            val fast = freqs.count { it > slowest }
            if (fast == 0) fallback else fast.coerceIn(2, 4)
        }.getOrDefault(fallback)
    }

    /**
     * Notula 0.2.14: ringkasan CPU untuk log proses: chip, frekuensi maksimum tiap inti (MHz), inti kembar (SMT),
     * dan inti yang sedang aktif. Dipakai untuk melihat inti mana yang dipakai Whisper.
     */
    fun cpuSummary(): String = runCatching {
        val cpus = File("/sys/devices/system/cpu").listFiles { f -> f.name.matches(Regex("cpu\\d+")) }.orEmpty()
            .sortedBy { it.name.removePrefix("cpu").toInt() }
        val freq = cpus.joinToString(",") { c ->
            val mhz = File(c, "cpufreq/cpuinfo_max_freq").takeIf(File::canRead)?.readText()?.trim()?.toLongOrNull()?.div(1000)
            "${c.name.removePrefix("cpu")}:${mhz ?: "?"}"
        }
        val smt = cpus.mapNotNull { c ->
            File(c, "topology/thread_siblings_list").takeIf(File::canRead)?.readText()?.trim()
        }.distinct().filter { it.contains(',') || it.contains('-') }
        val online = File("/sys/devices/system/cpu/online").takeIf(File::canRead)?.readText()?.trim() ?: "?"
        val soc = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
        "chip=$soc inti=${cpus.size} aktif=$online MHz=[$freq]" + (if (smt.isNotEmpty()) " SMT=${smt.joinToString(";")}" else "")
    }.getOrDefault("cpu=?")

    /**
     * Notula 0.2.11: Rapikan dan Kenali pembicara bergiliran, tidak berjalan bersamaan. Keduanya memakai semua inti
     * cepat; bila bersamaan masing-masing melambat dan HP cepat panas (throttling).
     */
    private val heavyLock = Mutex()

    /** Tunggu giliran. Mengembalikan false bila [cancelled] menjadi true selama menunggu. */
    suspend fun acquireHeavy(onWaiting: () -> Unit, cancelled: () -> Boolean): Boolean {
        var told = false
        while (!heavyLock.tryLock()) {
            if (cancelled()) return false
            if (!told) {
                told = true
                onWaiting()
            }
            delay(500)
        }
        return true
    }

    /** Notula 0.3.5: sedang merekam (termasuk dijeda) atau menyelesaikan teksnya. */
    val recordingActive: Boolean get() = RecordingController.state.value.phase != Phase.IDLE

    /**
     * Notula 0.3.5: proses latar berhenti sementara selama merekam. Dulu Rapikan rekaman sebelumnya tetap memakai semua
     * inti cepat, sehingga model live lama dimuat dan teks live tertinggal. [onWaiting] dipanggil sekali bila perlu
     * menunggu, [onTick] tiap setengah detik (menunggu bukan macet).
     */
    suspend fun yieldToRecording(onWaiting: () -> Unit = {}, onTick: () -> Unit = {}, cancelled: () -> Boolean) {
        if (!recordingActive) return
        onWaiting()
        while (recordingActive && !cancelled()) {
            onTick()
            delay(500)
        }
        onTick()
    }

    fun releaseHeavy() {
        runCatching { heavyLock.unlock() }
    }
}
