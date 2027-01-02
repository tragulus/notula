package id.tragulus.kerani.settings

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
 * Preferensi layar Pengaturan.
 * Disimpan di SharedPreferences dan diekspos sebagai StateFlow agar tampilan ikut berubah langsung.
 */
/**
 * Mesin live dari nilai tersimpan: pilihan eksplisit ("tinyasr"/"sherpa")
 * dipertahankan apa adanya; belum pernah memilih (null) atau nilai asing
 * jatuh ke TinyASR sebagai bawaan.
 */
internal fun resolveLiveEngine(stored: String?): String =
    if (stored == "sherpa" || stored == "tinyasr") stored else "tinyasr"

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("notula_settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(ThemeMode.fromId(prefs.getString(KEY_THEME, null)))
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    private val _consentReminder = MutableStateFlow(prefs.getBoolean(KEY_CONSENT, true))
    val consentReminder: StateFlow<Boolean> = _consentReminder.asStateFlow()

    /** Notula 0.2.1: model Rapikan yang dipakai ("medium" atau "turbo"). */
    private val _refineModel = MutableStateFlow(prefs.getString(KEY_REFINE_MODEL, null) ?: "medium")
    val refineModel: StateFlow<String> = _refineModel.asStateFlow()

    /**
     * Rapikan ditawarkan atau tidak. Mati dari awal: di rekaman nyata hasil Whisper sering kalah dari TinyASR. Perapian
     * otomatis TinyASR sesudah teks tertinggal tidak bergantung pada ini.
     */
    private val _refineEnabled = MutableStateFlow(prefs.getBoolean(KEY_REFINE_ENABLED, false))
    val refineEnabled: StateFlow<Boolean> = _refineEnabled.asStateFlow()

    fun setRefineEnabled(on: Boolean) {
        prefs.edit { putBoolean(KEY_REFINE_ENABLED, on) }
        _refineEnabled.value = on
    }

    /**
     * Mesin transkrip live: "tinyasr" bawaan, "sherpa" tambahan opsional.
     * Kunci hanya ditulis saat pengguna memilih di Pengaturan, jadi pilihan
     * Sherpa yang eksplisit tetap dihormati; yang belum pernah memilih
     * (termasuk pemasangan baru) memakai TinyASR.
     */
    private val _liveEngine = MutableStateFlow(resolveLiveEngine(prefs.getString(KEY_LIVE_ENGINE, null)))
    val liveEngine: StateFlow<String> = _liveEngine.asStateFlow()

    /**
     * Bahasa TinyASR di Pengaturan: "auto" (deteksi tinylid di awal rekaman)
     * atau kode bahasa katalog ("id" bawaan, "ms", "en"). Bawaan tetap "id"
     * seperti sebelumnya; "auto" hanya bila dipilih pengguna.
     */
    private val _tinyLanguage = MutableStateFlow(prefs.getString(KEY_TINY_LANGUAGE, null) ?: "id")
    val tinyLanguage: StateFlow<String> = _tinyLanguage.asStateFlow()

    /** Bahasa manual terakhir yang dipilih; cadangan mode Otomatis bila deteksi ragu. */
    val tinyLastManualLanguage: String
        get() = prefs.getString(KEY_TINY_LAST_MANUAL, null) ?: "id"

    fun setTinyLanguage(id: String) {
        prefs.edit {
            putString(KEY_TINY_LANGUAGE, id)
            if (id != "auto") putString(KEY_TINY_LAST_MANUAL, id)
        }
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
        const val KEY_REFINE_ENABLED = "refine_enabled"
        const val KEY_REFINE_MODEL = "refine_model"
        const val KEY_LIVE_ENGINE = "live_engine"
        const val KEY_TINY_LANGUAGE = "tiny_language"
        const val KEY_TINY_LAST_MANUAL = "tiny_last_manual_language"
    }
}
