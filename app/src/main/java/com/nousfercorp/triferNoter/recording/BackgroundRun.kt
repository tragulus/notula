package com.nousfercorp.triferNoter.recording

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Notula 0.2.7: izin agar Notula tidak dibatasi penghemat baterai, supaya rekaman dan transkrip live tetap
 * berjalan saat layar terkunci. Banyak HP (Huawei, Honor, OPPO, realme, vivo, Xiaomi) membekukan aplikasi di
 * latar walau ada notifikasi rekam, kecuali aplikasi dikecualikan dari optimasi baterai.
 */
object BackgroundRun {
    /** Ditanyakan paling banyak sekali per proses agar tidak mengganggu. */
    @Volatile var askedThisRun = false

    fun isExempt(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true

    /** Buka dialog sistem "Izinkan berjalan di latar". Bila HP tidak menyediakannya, buka daftar atau info aplikasi. */
    @SuppressLint("BatteryLife") // aplikasi perekam dipasang langsung (bukan Play Store); pengecualian memang dibutuhkan
    fun requestExemption(context: Context) {
        val candidates = listOf(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            appDetails(context),
        )
        for (intent in candidates) {
            if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        }
    }

    fun appDetails(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
}
