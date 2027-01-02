package id.tragulus.kerani.util

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Notula 0.2.12: log proses di perangkat, untuk mencari tahu kenapa Rapikan/Kenali pembicara berhenti saat layar
 * mati. Dicatat: mulai/selesai layanan, wake lock, kemajuan berkala, layar nyala/mati, mode hemat daya, Doze, suhu,
 * memori rendah, dan alasan proses sebelumnya berakhir (Android 11+). Tidak berisi isi transkrip atau audio.
 * Dibagikan pengguna sendiri lewat Pengaturan > Latar dan proses > Kirim log.
 */
object ProcessLog {
    private const val MAX_BYTES = 512 * 1024L
    private const val PREFS = "process_log"
    private const val KEY_LAST_EXIT = "last_exit_ts"

    private var dir: File? = null
    private val lock = Any()
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    private fun file(): File? = dir?.let { File(it, "proses.log") }

    fun log(tag: String, msg: String) {
        val f = file() ?: return
        val line = "${fmt.format(Date())} [$tag] $msg\n"
        synchronized(lock) {
            runCatching {
                if (f.length() > MAX_BYTES) {
                    val old = File(f.parentFile, "proses.1.log")
                    old.delete()
                    f.renameTo(old)
                }
                f.appendText(line)
            }
        }
    }

    /** Dipanggil sekali dari Application.onCreate. */
    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "logs").apply { mkdirs() }
        log("app", "=== proses dimulai: ${appVersion(ctx)}, ${device()}")
        log("app", "daya: ${powerState(ctx)}")
        logExitReasons(ctx)
        registerReceivers(ctx.applicationContext)
    }

    fun appVersion(ctx: Context): String = runCatching {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        "Kerani ${pi.versionName} (${if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else 0})"
    }.getOrDefault("Kerani ?")

    fun device(): String =
        "${Build.MANUFACTURER} ${Build.MODEL} (${Build.BRAND}/${Build.DEVICE}), Android ${Build.VERSION.RELEASE} " +
            "API ${Build.VERSION.SDK_INT}, build ${Build.DISPLAY}, ${sysProp("ro.build.version.magic")}" +
            "${sysProp("ro.build.version.emui")}"

    private fun sysProp(key: String): String = runCatching {
        val c = Class.forName("android.os.SystemProperties")
        val v = c.getMethod("get", String::class.java).invoke(null, key) as? String
        if (v.isNullOrBlank()) "" else "$key=$v "
    }.getOrDefault("")

    /** Keadaan daya saat ini dalam satu baris. */
    fun powerState(ctx: Context): String {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val parts = ArrayList<String>()
        runCatching { parts += "layar=" + if (pm.isInteractive) "nyala" else "mati" }
        runCatching { parts += "bebasOptimasiBaterai=" + pm.isIgnoringBatteryOptimizations(ctx.packageName) }
        runCatching { parts += "hematDaya=" + pm.isPowerSaveMode }
        runCatching { parts += "doze=" + pm.isDeviceIdleMode }
        runCatching { parts += "suhu=" + thermalName(pm.currentThermalStatus) }
        runCatching {
            val usm = ctx.getSystemService(UsageStatsManager::class.java)
            parts += "standby=" + bucketName(usm.appStandbyBucket)
        }
        runCatching {
            val am = ctx.getSystemService(ActivityManager::class.java)
            parts += "latarDibatasi=" + am.isBackgroundRestricted
        }
        runCatching {
            val bm = ctx.getSystemService(BatteryManager::class.java)
            parts += "baterai=" + bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%" +
                if (bm.isCharging) " (mengisi)" else ""
        }
        return parts.joinToString(", ")
    }

    /** Ringkas untuk catatan kemajuan berkala. */
    fun briefState(ctx: Context): String {
        val pm = ctx.getSystemService(PowerManager::class.java)
        return runCatching {
            "layar=${if (pm.isInteractive) "nyala" else "mati"} doze=${pm.isDeviceIdleMode} " +
                "hemat=${pm.isPowerSaveMode} suhu=${thermalName(pm.currentThermalStatus)}"
        }.getOrDefault("")
    }

    private fun thermalName(s: Int) = when (s) {
        PowerManager.THERMAL_STATUS_NONE -> "normal"
        PowerManager.THERMAL_STATUS_LIGHT -> "hangat"
        PowerManager.THERMAL_STATUS_MODERATE -> "panas-sedang"
        PowerManager.THERMAL_STATUS_SEVERE -> "panas"
        PowerManager.THERMAL_STATUS_CRITICAL -> "kritis"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "darurat"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "mati"
        else -> "?$s"
    }

    private fun bucketName(b: Int) = when (b) {
        UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "active"
        UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "working_set"
        UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "frequent"
        UsageStatsManager.STANDBY_BUCKET_RARE -> "rare"
        45 -> "restricted"
        else -> "?$b"
    }

    /** Android 11+: alasan proses Notula sebelumnya berakhir (dibunuh sistem, kehabisan memori, crash, dll.). */
    private fun logExitReasons(ctx: Context) {
        if (Build.VERSION.SDK_INT < 30) {
            log("app", "alasan berakhirnya proses sebelumnya tidak tersedia (Android < 11)")
            return
        }
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val last = prefs.getLong(KEY_LAST_EXIT, 0L)
            val am = ctx.getSystemService(ActivityManager::class.java)
            val list = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 10)
                .filter { it.timestamp > last }
                .sortedBy { it.timestamp }
            for (e in list) {
                log(
                    "keluar",
                    "${fmt.format(Date(e.timestamp))} alasan=${exitName(e.reason)} status=${e.status} " +
                        "kepentingan=${e.importance} pss=${e.pss / 1024}MB rss=${e.rss / 1024}MB " +
                        "ket=${e.description ?: "-"}",
                )
            }
            list.maxOfOrNull { it.timestamp }?.let { prefs.edit().putLong(KEY_LAST_EXIT, it).apply() }
        }.onFailure { log("keluar", "gagal membaca: ${it.message}") }
    }

    private fun exitName(r: Int) = when (r) {
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_FREEZER -> "FREEZER"
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "PACKAGE_STATE_CHANGE"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "PACKAGE_UPDATED"
        else -> "UNKNOWN($r)"
    }

    private fun registerReceivers(app: Context) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                app,
                object : BroadcastReceiver() {
                    override fun onReceive(c: Context, i: Intent) {
                        log("sistem", "${i.action?.substringAfterLast('.')}: ${briefState(c)}")
                    }
                },
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.onFailure { log("sistem", "gagal mendaftar penerima siaran: ${it.message}") }
    }

    /**
     * Pemantau tidur CPU untuk dipanggil tiap detik dari penjaga layanan. Bila jam nyata maju jauh lebih cepat
     * daripada jam aktif CPU, berarti CPU sempat tidur walau wake lock dipegang.
     */
    class SleepWatch(private val tag: String) {
        private var lastElapsed = SystemClock.elapsedRealtime()
        private var lastUptime = SystemClock.uptimeMillis()

        fun tick() {
            val e = SystemClock.elapsedRealtime()
            val u = SystemClock.uptimeMillis()
            val slept = (e - lastElapsed) - (u - lastUptime)
            if (slept > 5_000) log(tag, "CPU sempat tidur ${slept / 1000} dtk walau wake lock dipegang")
            lastElapsed = e
            lastUptime = u
        }
    }

    /** Satu berkas teks gabungan (log lama + baru + keadaan sekarang) di cache/exports, siap dibagikan. */
    fun shareIntent(ctx: Context): Intent? = runCatching {
        val out = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val target = File(out, "notula-log-$stamp.txt")
        synchronized(lock) {
            target.writeText(
                "${appVersion(ctx)}\n${device()}\nSekarang: ${powerState(ctx)}\n\n",
            )
            val d = dir ?: File(ctx.filesDir, "logs")
            listOf(File(d, "proses.1.log"), File(d, "proses.log")).filter { it.exists() }
                .forEach { target.appendText(it.readText()) }
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", target)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Log proses Kerani")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(send, "Kirim log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }.getOrNull()
}
