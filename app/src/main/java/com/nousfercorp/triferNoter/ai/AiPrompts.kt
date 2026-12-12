package com.nousfercorp.triferNoter.ai

// Notula 0.2.15: template dan teks prompt AI dipisah dari AiExportBuilder (yang memakai tabel Room) agar Paket AI di
// Mac memakai prompt yang sama persis (berkas ini disalin ke :desktop saat build).

/** Template prompt untuk chat AI. [id] disimpan di preferensi, jangan diubah. */
enum class AiTemplate(val id: String) {
    LECTURE("kuliah"),
    MEETING("rapat"),
    ACTIONS("aksi"),
    CUSTOM("kustom"),
    NONE("polos"),
    ;

    companion object {
        fun fromId(id: String?): AiTemplate = entries.firstOrNull { it.id == id } ?: LECTURE
    }
}

/** Teks prompt per template, dipakai Kirim ke AI dan Paket AI (HP dan Mac). */
object AiPrompts {
    const val DEFAULT_CUSTOM = "Rangkum transkrip berikut dalam Bahasa Indonesia."

    const val CAVEAT =
        "Catatan: transkrip dibuat otomatis dari rekaman suara sehingga mungkin ada salah dengar, terutama pada nama " +
            "orang dan istilah. Jangan mengarang informasi yang tidak ada di transkrip; bila tidak jelas, tulis " +
            "\"tidak jelas\"."

    val LECTURE_PROMPT = """
        Kamu adalah asisten belajar. Dari transkrip kuliah/presentasi berikut, buat dalam Bahasa Indonesia:
        1. Ringkasan singkat (5-8 kalimat).
        2. Poin-poin utama dalam bentuk daftar.
        3. Istilah penting beserta penjelasan singkatnya.
        4. Kesimpulan.
        5. Lima pertanyaan latihan beserta jawabannya.
        $CAVEAT
    """.trimIndent()

    val MEETING_PROMPT = """
        Kamu adalah notulis profesional. Dari transkrip rapat berikut, buat notulen dalam Bahasa Indonesia:
        1. Topik/agenda yang dibahas.
        2. Ringkasan pembahasan per topik.
        3. Keputusan yang diambil.
        4. Action items: tugas, penanggung jawab (bila disebut), dan tenggat (bila disebut), dalam bentuk tabel.
        5. Pertanyaan atau isu yang masih terbuka.
        $CAVEAT
    """.trimIndent()

    val ACTIONS_PROMPT = """
        Dari transkrip berikut, ambil HANYA action items (tugas yang harus dikerjakan) dalam Bahasa Indonesia, dalam
        bentuk daftar: tugas, penanggung jawab (bila disebut), tenggat (bila disebut). Jika tidak ada, tulis
        "Tidak ada action item".
        $CAVEAT
    """.trimIndent()

    /** Isi prompt untuk [template]. Kosong bila [AiTemplate.NONE]. Placeholder {judul} {tanggal} {durasi} diganti. */
    fun promptFor(template: AiTemplate, custom: String, title: String, date: String, duration: String): String {
        val raw = when (template) {
            AiTemplate.LECTURE -> LECTURE_PROMPT
            AiTemplate.MEETING -> MEETING_PROMPT
            AiTemplate.ACTIONS -> ACTIONS_PROMPT
            AiTemplate.CUSTOM -> custom.trim().ifBlank { DEFAULT_CUSTOM }
            AiTemplate.NONE -> ""
        }
        return raw.replace("{judul}", title).replace("{tanggal}", date).replace("{durasi}", duration)
    }

}
