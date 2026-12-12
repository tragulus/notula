package id.tragulus.notula.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.tragulus.notula.desktop.engine.Settings
import java.util.Locale

/**
 * Notula Mac 0.2.16: dua bahasa antarmuka (Indonesia/Inggris). Pilihan di Pengaturan: "system" (ikut bahasa macOS),
 * "id", atau "en". Teks ditulis berpasangan di tempat dipakai: tr("Indonesia", "English").
 */
object Lang {
    var en by mutableStateOf(resolve(Settings.uiLanguage))

    fun resolve(pref: String): Boolean = when (pref) {
        "en" -> true
        "id" -> false
        else -> Locale.getDefault().language !in setOf("id", "in")
    }

    fun set(pref: String) {
        Settings.uiLanguage = pref
        en = resolve(pref)
    }

    /** Lokal untuk tanggal dan angka sesuai bahasa antarmuka. */
    val locale: Locale get() = if (en) Locale.ENGLISH else Locale.forLanguageTag("id-ID")
}

fun tr(id: String, en: String): String = if (Lang.en) en else id
