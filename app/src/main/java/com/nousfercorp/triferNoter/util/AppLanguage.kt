package com.nousfercorp.triferNoter.util

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Notula 0.2.16: bahasa antarmuka HP, "system" (ikut bahasa HP), "id", atau "en". Di Android 13 ke atas memakai bahasa
 * per aplikasi bawaan Android (juga muncul di Setelan > Aplikasi > Notula > Bahasa); di versi lebih lama, pilihan disimpan
 * dan dipasang ke Activity lewat [wrap].
 */
object AppLanguage {
    private const val PREFS = "notula_bahasa"
    private const val KEY = "ui_language"

    fun current(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            val list = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (list == null || list.isEmpty) return "system"
            return when (list[0].language) { "en" -> "en"; "id", "in" -> "id"; else -> "system" }
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "system") ?: "system"
    }

    fun set(activity: Activity, tag: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (tag == "system") LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        } else {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).apply()
            activity.recreate()
        }
    }

    /** Untuk Android 12 ke bawah: Context dengan bahasa pilihan. Di Android 13 ke atas tidak mengubah apa pun. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val tag = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "system") ?: "system"
        if (tag == "system") return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }
}
