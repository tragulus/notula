package com.nousfercorp.triferNoter.refine

import android.content.Context

/**
 * Notula 0.2.14: kecepatan Rapikan yang terukur di HP ini (RTF = waktu proses / durasi audio) per model. Dipakai untuk
 * perkiraan lama di kartu Rapikan; tanpa ukuran, kartu memakai angka benchmark.
 */
object RefineSpeed {
    private const val PREFS = "refine_speed"

    fun get(context: Context, model: String): Float? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(model, -1f).takeIf { it > 0f }

    /** Notula 0.3.3: ukuran lama tidak berlaku lagi setelah model dibuat ulang. */
    fun clear(context: Context, model: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(model).apply()
    }

    /** Disimpan bila sedikitnya 5 menit audio terukur; dirata-rata dengan ukuran sebelumnya. */
    fun save(context: Context, model: String, rtf: Double) {
        if (rtf <= 0.0 || rtf.isNaN()) return
        val old = get(context, model)
        val v = if (old == null) rtf.toFloat() else (old * 0.4f + rtf.toFloat() * 0.6f)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat(model, v).apply()
    }
}
