package com.nousfercorp.triferNoter.settings

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Pilihan tema aplikasi. */
enum class ThemeMode(val id: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

/**
 * Berkas baru di Notula (bukan dari Trifer Noter): preferensi layar Pengaturan.
 * Disimpan di SharedPreferences dan diekspos sebagai StateFlow agar tampilan ikut berubah langsung.
 */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("notula_settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(ThemeMode.fromId(prefs.getString(KEY_THEME, null)))
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    private val _consentReminder = MutableStateFlow(prefs.getBoolean(KEY_CONSENT, true))
    val consentReminder: StateFlow<Boolean> = _consentReminder.asStateFlow()

    /** Notula 0.2.1: model Rapikan yang dipakai ("medium" atau "turbo"). */
    private val _refineModel = MutableStateFlow(prefs.getString(KEY_REFINE_MODEL, null) ?: "medium")
    val refineModel: StateFlow<String> = _refineModel.asStateFlow()

    /** Prototipe TinyASR: mesin transkrip live ("sherpa" bawaan atau "tinyasr"). */
    private val _liveEngine = MutableStateFlow(prefs.getString(KEY_LIVE_ENGINE, null) ?: "sherpa")
    val liveEngine: StateFlow<String> = _liveEngine.asStateFlow()

    /** Bahasa TinyASR pilihan manual di Pengaturan ("id" bawaan atau "en"). */
    private val _tinyLanguage = MutableStateFlow(prefs.getString(KEY_TINY_LANGUAGE, null) ?: "id")
    val tinyLanguage: StateFlow<String> = _tinyLanguage.asStateFlow()

    fun setTinyLanguage(id: String) {
        prefs.edit { putString(KEY_TINY_LANGUAGE, id) }
        _tinyLanguage.value = id
    }

    fun setLiveEngine(id: String) {
        prefs.edit { putString(KEY_LIVE_ENGINE, id) }
        _liveEngine.value = id
    }

    fun setRefineModel(id: String) {
        prefs.edit { putString(KEY_REFINE_MODEL, id) }
        _refineModel.value = id
    }

    fun setTheme(mode: ThemeMode) {
        prefs.edit { putString(KEY_THEME, mode.id) }
        _theme.value = mode
    }

    fun setConsentReminder(on: Boolean) {
        prefs.edit { putBoolean(KEY_CONSENT, on) }
        _consentReminder.value = on
    }

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_CONSENT = "consent_reminder"
        const val KEY_REFINE_MODEL = "refine_model"
        const val KEY_LIVE_ENGINE = "live_engine"
        const val KEY_TINY_LANGUAGE = "tiny_language"
    }
}
