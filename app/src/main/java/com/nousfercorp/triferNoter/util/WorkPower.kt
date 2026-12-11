package com.nousfercorp.triferNoter.util

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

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
}
