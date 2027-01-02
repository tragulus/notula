package id.tragulus.kerani.importer

import id.tragulus.kerani.speakers.LabelerState
import id.tragulus.kerani.speakers.SpeakerSpan
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * Notula 0.2.13: format titik simpan Rapikan dan Kenali pembicara, dipisah dari layanan agar bisa diuji di JVM
 * (lihat ResumeTest). Format biner sama dengan 0.2.11, jadi titik simpan lama tetap terbaca.
 */
object Checkpoints {
    const val REFINE_MAGIC = 0x4E525031 // "NRP1"
    const val SPEAKERS_MAGIC = 0x4E535033 // "NSP3": satu sidik suara per orang per jendela; titik simpan lama tidak bisa dilanjutkan
    private const val MAX_UTF_CHARS = 10_000
    private const val WAV_HEADER = 44L

    /** Segmen hasil Rapikan yang sudah jadi (tanpa id rekaman). */
    data class RefineSeg(val startMs: Long, val endMs: Long, val text: String, val doubts: String = "", val wordTimes: String = "")

    /** [next] = indeks potongan berikutnya yang belum diproses. */
    data class Refine(val chunkCount: Int, val next: Int, val segments: List<RefineSeg>) {
        val fraction: Float get() = if (chunkCount <= 0) 0f else next.toFloat() / chunkCount
    }

    fun encodeRefine(c: Refine): ByteArray {
        val bos = ByteArrayOutputStream()
        DataOutputStream(bos).use { o ->
            o.writeInt(REFINE_MAGIC)
            o.writeInt(c.chunkCount)
            o.writeInt(c.next)
            o.writeInt(c.segments.size)
            for (s in c.segments) {
                o.writeLong(s.startMs)
                o.writeLong(s.endMs)
                o.writeUTF(s.text.take(MAX_UTF_CHARS))
            }
            // Di ujung supaya titik simpan dari versi lama tetap terbaca.
            for (s in c.segments) o.writeUTF(s.doubts.take(MAX_UTF_CHARS))
            for (s in c.segments) o.writeUTF(s.wordTimes.take(MAX_UTF_CHARS))
        }
        return bos.toByteArray()
    }

    /** null bila bukan titik simpan Rapikan atau rusak. */
    fun decodeRefine(bytes: ByteArray): Refine? = runCatching {
        DataInputStream(ByteArrayInputStream(bytes)).use { i ->
            if (i.readInt() != REFINE_MAGIC) return null
            val count = i.readInt()
            val next = i.readInt().coerceIn(0, count)
            val n = i.readInt()
            val segs = List(n) { RefineSeg(i.readLong(), i.readLong(), i.readUTF()) }
            val marked = if (i.available() > 0) segs.map { it.copy(doubts = i.readUTF()) } else segs
            Refine(count, next, if (i.available() > 0) marked.map { it.copy(wordTimes = i.readUTF()) } else marked)
        }
    }.getOrNull()

    /** Hanya kepala berkas: cukup untuk "Melanjutkan dari X%" tanpa membaca semua segmen. */
    fun peekRefineFraction(bytes: ByteArray): Float = runCatching {
        DataInputStream(ByteArrayInputStream(bytes)).use { i ->
            if (i.readInt() != REFINE_MAGIC) return 0f
            val count = i.readInt()
            val next = i.readInt()
            if (count <= 0) 0f else (next.toFloat() / count).coerceIn(0f, 1f)
        }
    }.getOrDefault(0f)

    data class Speakers(val wavLength: Long, val shift: Float, val state: LabelerState) {
        val fraction: Float get() {
            val total = ((wavLength - WAV_HEADER) / 2).coerceAtLeast(1L)
            return (state.offset.toFloat() / total).coerceIn(0f, 1f)
        }

        /** Berlaku untuk WAV sepanjang [length] bita: berkas yang sama, atau yang sama dan sudah bertambah panjang. */
        fun fits(length: Long): Boolean = wavLength <= length && WAV_HEADER + state.offset * 2 <= length
    }

    fun encodeSpeakers(c: Speakers): ByteArray {
        val bos = ByteArrayOutputStream()
        DataOutputStream(bos).use { o ->
            o.writeInt(SPEAKERS_MAGIC)
            o.writeLong(c.wavLength)
            o.writeFloat(c.shift)
            o.writeLong(c.state.offset)
            o.writeInt(c.state.spans.size)
            for (sp in c.state.spans) {
                o.writeLong(sp.startMs)
                o.writeLong(sp.endMs)
                o.writeInt(sp.speaker)
            }
            o.writeInt(c.state.voices.size)
            for (v in c.state.voices) {
                o.writeInt(v.size)
                for (x in v) o.writeFloat(x)
            }
        }
        return bos.toByteArray()
    }

    fun decodeSpeakers(bytes: ByteArray): Speakers? = runCatching {
        DataInputStream(ByteArrayInputStream(bytes)).use { i ->
            if (i.readInt() != SPEAKERS_MAGIC) return null
            val len = i.readLong()
            val shift = i.readFloat()
            val offset = i.readLong()
            val spans = List(i.readInt()) { SpeakerSpan(i.readLong(), i.readLong(), i.readInt()) }
            val voices = List(i.readInt()) { FloatArray(i.readInt()) { i.readFloat() } }
            Speakers(len, shift, LabelerState(offset, spans, voices))
        }
    }.getOrNull()

    fun peekSpeakersFraction(bytes: ByteArray): Float = runCatching {
        DataInputStream(ByteArrayInputStream(bytes)).use { i ->
            if (i.readInt() != SPEAKERS_MAGIC) return 0f
            val len = i.readLong()
            i.readFloat()
            val offset = i.readLong()
            val total = ((len - WAV_HEADER) / 2).coerceAtLeast(1L)
            (offset.toFloat() / total).coerceIn(0f, 1f)
        }
    }.getOrDefault(0f)

    /**
     * Transkripsi pertama: titik lanjut = akhir segmen terakhir yang sudah tersimpan (segmen disimpan satu per satu
     * ke basis data, jadi basis data sendiri adalah titik simpannya). Mengembalikan sampel awal.
     */
    fun transcriptResumeSample(segmentEndsMs: List<Long>, totalSamples: Long, sampleRate: Int = 16_000): Long {
        val endMs = segmentEndsMs.maxOrNull() ?: return 0L
        return (endMs * sampleRate / 1000).coerceIn(0L, totalSamples)
    }
}

/** Notula 0.2.13: cara proses berakhir, dan apakah kemajuannya disimpan. */
enum class JobEnd {
    /** Selesai dan hasil sudah disimpan. */
    SUCCESS,

    /** Dihentikan sistem (proses dimatikan, layar mati): disimpan dan dilanjutkan otomatis. */
    SYSTEM_STOP,

    /** Penjaga macet atau galat: kemajuan disimpan, dilanjutkan saat pengguna menjalankannya lagi. */
    STALL_OR_ERROR,

    /** Batal oleh pengguna, memilih simpan kemajuan. */
    USER_CANCEL_KEEP,

    /** Batal oleh pengguna, memilih buang kemajuan. */
    USER_CANCEL_DISCARD,
    ;

    /** Titik simpan dipertahankan? Hanya hasil yang selesai atau pilihan "buang" milik pengguna yang menghapusnya. */
    val keepCheckpoint: Boolean get() = this != SUCCESS && this != USER_CANCEL_DISCARD

    /** Dilanjutkan otomatis saat layanan dimulai ulang atau aplikasi dibuka? */
    val autoResume: Boolean get() = this == SYSTEM_STOP

    companion object {
        fun of(success: Boolean, userCancelled: Boolean, discardRequested: Boolean, failed: Boolean): JobEnd = when {
            success -> SUCCESS
            userCancelled && discardRequested -> USER_CANCEL_DISCARD
            userCancelled -> USER_CANCEL_KEEP
            failed -> STALL_OR_ERROR
            else -> SYSTEM_STOP
        }
    }
}
