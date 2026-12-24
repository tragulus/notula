package id.tragulus.notula.core

/** Model data bersama Android dan Mac. Id pembicara stabil di dalam satu berkas .notula. */
data class RecordingMeta(
    val formatVersion: Int = NotulaFile.FORMAT_VERSION,
    val title: String,
    val createdAtEpochMs: Long,
    val durationMs: Long,
    val sourceDevice: String = "",
    val audioEntry: String = "audio.wav",
)

data class TranscriptSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val speakerId: Int? = null,
    /** "live" atau "rapikan". */
    val source: String = "live",
    /** Notula 0.3.4: teks dikoreksi pengguna; dipertahankan saat Transkrip/Rapikan diulang. */
    val edited: Boolean = false,
)

data class Speaker(
    val id: Int,
    val name: String,
    /** Sidik suara (embedding) opsional, apa adanya dari mesin diarization. */
    val embedding: FloatArray? = null,
) {
    override fun equals(other: Any?): Boolean =
        other is Speaker && id == other.id && name == other.name &&
            ((embedding == null && other.embedding == null) ||
                (embedding != null && other.embedding != null && embedding.contentEquals(other.embedding)))

    override fun hashCode(): Int = 31 * id + name.hashCode()
}

data class FieldNote(
    val atMs: Long,
    val text: String,
    val photoEntry: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

data class MeetingNotes(
    val summary: String = "",
    val decisions: List<String> = emptyList(),
    val actionItems: List<ActionItem> = emptyList(),
    val fieldNotes: List<FieldNote> = emptyList(),
    /** 0.2.16: bahasa catatan rapat, "id" atau "en"; judul bagian ekspor mengikutinya. */
    val language: String = "id",
)

data class ActionItem(
    val text: String,
    val owner: String = "",
    val dueEpochMs: Long? = null,
    val done: Boolean = false,
    /** Notula 0.2.16: tenggat seperti diucapkan ("Jumat", "akhir Desember"); kosong bila tidak disebut. */
    val dueText: String = "",
)

/** Satu rekaman utuh dalam format .notula (audio dirujuk lewat nama entri zip). */
data class NotulaDocument(
    val meta: RecordingMeta,
    val segments: List<TranscriptSegment> = emptyList(),
    val speakers: List<Speaker> = emptyList(),
    val notes: MeetingNotes = MeetingNotes(),
) {
    /** Peserta yang benar-benar muncul di transkrip (pelajaran bug 140 peserta, 0.2.10). */
    val speakingParticipants: List<Speaker>
        get() {
            val spoken = segments.filter { it.text.isNotBlank() }.mapNotNull { it.speakerId }.toSet()
            return speakers.filter { it.id in spoken }
        }
}
