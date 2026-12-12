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
        get() = prefs.get("refine_model", MacModel.ACCURATE.id)
        set(v) { prefs.put("refine_model", v); prefs.flush() }

    /** Notula Mac 0.2.15: mesin Buat catatan rapat: "auto", "apple", "qwen", atau "gemma". */
    var notesEngine: String
        get() = prefs.get("notes_engine", "auto")
        set(v) { prefs.put("notes_engine", v); prefs.flush() }
}
