package id.tragulus.notula.desktop.engine

import java.util.prefs.Preferences

/** Notula Mac 0.2.14: pengaturan yang diingat antarsesi (java.util.prefs). */
object Settings {
    private val prefs = Preferences.userRoot().node("id/tragulus/notula")

    /** "system", "light", atau "dark". */
    var theme: String
        get() = prefs.get("theme", "system")
        set(v) { prefs.put("theme", v); prefs.flush() }

    /** Model Rapikan: "turbo" (Paling teliti, bawaan Mac karena GPU) atau "medium" (Cepat). */
    var refineModel: String
        get() = prefs.get("refine_model", if (Platform.isWindows) MacModel.FAST.id else MacModel.ACCURATE.id)
        set(v) { prefs.put("refine_model", v); prefs.flush() }

    /** Notula 0.2.20 (Windows): pakai GPU lewat Vulkan untuk Whisper bila ada. Berlaku setelah Notula dibuka ulang. */
    var gpuEnabled: Boolean
        get() = prefs.getBoolean("gpu", true)
        set(v) { prefs.putBoolean("gpu", v); prefs.flush() }

    /** Notula Mac 0.2.15: mesin Buat catatan rapat: "auto", "apple", "qwen", atau "gemma". */
    var notesEngine: String
        get() = prefs.get("notes_engine", "auto")
        set(v) { prefs.put("notes_engine", v); prefs.flush() }

    /** 0.2.16: bahasa antarmuka: "system" (ikut macOS), "id", atau "en". */
    var uiLanguage: String
        get() = prefs.get("ui_language", "system")
        set(v) { prefs.put("ui_language", v); prefs.flush() }

    /** 0.2.16: bahasa catatan rapat: "id" atau "en". */
    var notesLanguage: String
        get() = prefs.get("notes_language", "id")
        set(v) { prefs.put("notes_language", v); prefs.flush() }

    /** 0.2.16: bahasa transkrip: "auto" (Indonesia/Inggris per potongan), "id", atau "en". */
    var transcriptLanguage: String
        get() = prefs.get("transcript_language", "auto")
        set(v) { prefs.put("transcript_language", v); prefs.flush() }
}
