package id.tragulus.kerani.asr

import android.content.Context

/** Bahasa yang dipilih mode Otomatis di awal rekaman, supaya proses yang dilanjutkan tidak berganti bahasa. */
object RecordingLanguage {
    private fun prefs(context: Context) = context.getSharedPreferences("detected_language", Context.MODE_PRIVATE)

    fun save(context: Context, id: Long, language: TinyLanguage) {
        prefs(context).edit().putString(id.toString(), language.id).apply()
    }

    fun get(context: Context, id: Long): TinyLanguage? =
        prefs(context).getString(id.toString(), null)?.let { saved -> TinyLanguage.entries.firstOrNull { it.id == saved } }

    fun clear(context: Context, id: Long) {
        prefs(context).edit().remove(id.toString()).apply()
    }
}
