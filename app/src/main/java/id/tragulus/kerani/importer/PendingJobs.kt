package id.tragulus.kerani.importer

import android.content.Context
import java.io.File

/**
 * Notula 0.2.11: daftar proses yang belum selesai, disimpan di luar memori. Bila sistem mematikan aplikasi (mis. layar
 * mati di HP Honor/Huawei), proses dilanjutkan dari titik simpan terakhir saat layanan dimulai ulang oleh sistem atau
 * saat aplikasi dibuka lagi, tidak mulai dari 0.
 *
 * Notula 0.2.13: daftar tertunda dan titik simpan dipisah. [remove] hanya mencabut dari daftar lanjut-otomatis;
 * titik simpan tetap ada sehingga menjalankan proses yang sama lagi melanjutkan dari situ. Titik simpan hanya
 * dihapus oleh [discard]: setelah berhasil, atau bila pengguna memilih "buang kemajuan".
 */
object PendingJobs {
    private const val PREFS = "pending_jobs"
    private const val DISCARD_PREFS = "discard_jobs"
    private const val SOURCE_PREFS = "import_sources"

    data class Pending(val id: Long, val kind: JobKind, val extra: String)

    private fun key(id: Long, kind: JobKind) = "${kind.name}:$id"

    fun add(context: Context, id: Long, kind: JobKind, extra: String = "") {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key(id, kind), extra).commit()
        context.getSharedPreferences(DISCARD_PREFS, Context.MODE_PRIVATE).edit().remove(key(id, kind)).commit()
    }

    fun contains(context: Context, id: Long, kind: JobKind): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(key(id, kind))

    /** Cabut dari daftar lanjut-otomatis. Titik simpan tetap. */
    fun remove(context: Context, id: Long, kind: JobKind) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(key(id, kind)).commit()
    }

    /** Selesai, atau pengguna membuang kemajuan: lupakan juga titik simpannya. */
    fun discard(context: Context, id: Long, kind: JobKind) {
        remove(context, id, kind)
        checkpoint(context, id, kind).delete()
    }

    /** Pengguna memilih "buang kemajuan": layanan yang masih berjalan menghapus titik simpan saat berhenti. */
    fun requestDiscard(context: Context, id: Long, kind: JobKind) {
        context.getSharedPreferences(DISCARD_PREFS, Context.MODE_PRIVATE).edit().putBoolean(key(id, kind), true).commit()
    }

    fun takeDiscardRequest(context: Context, id: Long, kind: JobKind): Boolean {
        val p = context.getSharedPreferences(DISCARD_PREFS, Context.MODE_PRIVATE)
        val v = p.getBoolean(key(id, kind), false)
        if (v) p.edit().remove(key(id, kind)).commit()
        return v
    }

    fun all(context: Context): List<Pending> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.mapNotNull { (k, v) ->
            val kind = runCatching { JobKind.valueOf(k.substringBefore(':')) }.getOrNull() ?: return@mapNotNull null
            val id = k.substringAfter(':').toLongOrNull() ?: return@mapNotNull null
            Pending(id, kind, v as? String ?: "")
        }

    /** "Hentikan semua proses": tidak dilanjutkan otomatis, tetapi kemajuannya tetap disimpan. */
    fun clearAll(context: Context) {
        all(context).forEach { remove(context, it.id, it.kind) }
    }

    /** Berkas titik simpan satu proses. */
    fun checkpoint(context: Context, id: Long, kind: JobKind): File =
        File(File(context.filesDir, "jobs").apply { mkdirs() }, "${kind.name.lowercase()}-$id.bin")

    /** Kemajuan yang tersimpan (0..1) tanpa membaca seluruh titik simpan. */
    fun savedFraction(context: Context, id: Long, kind: JobKind): Float {
        val f = checkpoint(context, id, kind)
        if (!f.exists()) return 0f
        val head = runCatching { f.inputStream().use { s -> ByteArray(32).let { b -> b.copyOf(s.read(b).coerceAtLeast(0)) } } }
            .getOrNull() ?: return 0f
        return when (kind) {
            JobKind.REFINE -> Checkpoints.peekRefineFraction(head)
            JobKind.SPEAKERS -> Checkpoints.peekSpeakersFraction(head)
            JobKind.TRANSCRIBE -> 0f
        }
    }

    /** Tulis titik simpan secara atomik (berkas sementara lalu ganti nama). */
    fun writeCheckpoint(context: Context, id: Long, kind: JobKind, bytes: ByteArray) {
        val f = checkpoint(context, id, kind)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    fun readCheckpoint(context: Context, id: Long, kind: JobKind): ByteArray? =
        checkpoint(context, id, kind).takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() }

    /** Impor: berkas sumber yang belum selesai didekode ke WAV (izin bacanya disimpan permanen saat dipilih). */
    /** null: dekode selesai; salinan kiriman dari aplikasi lain ikut dihapus. */
    fun setImportSource(context: Context, id: Long, uri: String?) {
        if (uri == null) importSource(context, id)?.let { SharedImport.forget(context, it) }
        val e = context.getSharedPreferences(SOURCE_PREFS, Context.MODE_PRIVATE).edit()
        if (uri == null) e.remove(id.toString()) else e.putString(id.toString(), uri)
        e.commit()
    }

    /** Lupakan sumber impor yang rekamannya sudah dihapus. [existing] dibaca sesudah daftarnya, jadi impor baru aman. */
    suspend fun sweepImportSources(context: Context, existing: suspend () -> Set<Long>) {
        val all = context.getSharedPreferences(SOURCE_PREFS, Context.MODE_PRIVATE).all.toMap()
        val ids = existing()
        val (kept, gone) = all.entries.partition { it.key.toLongOrNull() in ids }
        gone.forEach { e -> e.key.toLongOrNull()?.let { setImportSource(context, it, null) } }
        SharedImport.sweep(context, kept.map { it.value.toString() })
    }

    fun importSource(context: Context, id: Long): String? =
        context.getSharedPreferences(SOURCE_PREFS, Context.MODE_PRIVATE).getString(id.toString(), null)
}
