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


    /**
     * Kerani: tiga lapis aturan tambahan prompt Paket AI (1 Jan 2027), dari bukti rapat anoa/babirusa:
     * istilah lokal salah dengar, label diarization menggabungkan banyak orang, angka/nama pernah salah.
     * [glossary] entri kamus istilah pengguna (boleh memuat varian salah dengar), [names] nama peserta dari
     * profil suara dan label pembicara yang sudah diganti nama. Bagian glosarium hilang bila keduanya kosong.
     */
    fun guidance(glossary: List<String>, names: List<String>): String = buildString {
        val terms = glossary.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val people = names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (terms.isNotEmpty() || people.isNotEmpty()) {
            append("Istilah dan nama yang benar dalam rapat ini:\n")
            terms.forEach { append("- ").append(it).append('\n') }
            if (people.isNotEmpty()) append("- Nama peserta: ").append(people.joinToString(", ")).append('\n')
            append(
                "Bila transkrip memuat bunyi yang mirip istilah atau nama di daftar itu, gunakan istilah/nama yang " +
                    "benar dan tandai koreksinya [koreksi: bunyi asli]; jangan mengganti diam-diam, dan jangan " +
                    "memaksakan istilah daftar pada bunyi yang tidak mirip.\n\n",
            )
        }
        append(
            "Identifikasi pembicara dari bukti, bukan dari label semata: label pembicara hasil diarization bisa " +
                "salah dan bisa menggabungkan beberapa orang dalam satu label. Kenali siapa bicara dari panggilan " +
                "nama oleh pembicara lain, perkenalan diri, dan rujukan ke ucapan sebelumnya; satu label boleh " +
                "dipecah menjadi beberapa orang berdasarkan bukti itu. Label yang sudah berupa nama peserta " +
                "dipercaya sebagai nama itu. Setiap dugaan nama wajib disertai kutipan timestamp buktinya dan " +
                "tingkat keyakinan (tinggi/sedang/rendah); tanpa bukti tulis \"tidak teridentifikasi\", " +
                "jangan dipaksakan.\n\n",
        )
        append(
            "Kejujuran transkrip: bagian yang hilang atau jeda panjang tanpa teks ditandai apa adanya, jangan " +
                "diisi karangan. Nama dan angka yang tidak jelas ditulis \"tidak jelas\", jangan ditebak. " +
                "Keputusan hanya yang dinyatakan eksplisit dalam transkrip. Action item tanpa penanggung jawab " +
                "atau tenggat yang disebut ditulis \"tidak disebut\".",
        )
    }

}
