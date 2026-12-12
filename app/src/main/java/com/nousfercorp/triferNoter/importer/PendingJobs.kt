package com.nousfercorp.triferNoter.importer

import android.content.Context
import java.io.File

/**
 * Notula 0.2.11: daftar Rapikan dan Kenali pembicara yang belum selesai, disimpan di luar memori. Bila sistem
 * mematikan aplikasi (mis. layar mati di HP Honor/Huawei), proses dilanjutkan dari titik simpan terakhir saat
 * layanan dimulai ulang oleh sistem atau saat aplikasi dibuka lagi, tidak mulai dari 0.
 */
object PendingJobs {
    private const val PREFS = "pending_jobs"

    data class Pending(val id: Long, val kind: JobKind, val extra: String)

    private fun key(id: Long, kind: JobKind) = "${kind.name}:$id"

    fun add(context: Context, id: Long, kind: JobKind, extra: String = "") {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key(id, kind), extra).commit()
    }

    fun contains(context: Context, id: Long, kind: JobKind): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(key(id, kind))

    /** Selesai, gagal, atau dibatalkan: lupakan juga titik simpannya. */
    fun remove(context: Context, id: Long, kind: JobKind) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(key(id, kind)).commit()
        checkpoint(context, id, kind).delete()
    }

    fun all(context: Context): List<Pending> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.mapNotNull { (k, v) ->
            val kind = runCatching { JobKind.valueOf(k.substringBefore(':')) }.getOrNull() ?: return@mapNotNull null
            val id = k.substringAfter(':').toLongOrNull() ?: return@mapNotNull null
            Pending(id, kind, v as? String ?: "")
        }

    fun clearAll(context: Context) {
        all(context).forEach { remove(context, it.id, it.kind) }
    }

    /** Berkas titik simpan satu proses. */
    fun checkpoint(context: Context, id: Long, kind: JobKind): File =
        File(File(context.filesDir, "jobs").apply { mkdirs() }, "${kind.name.lowercase()}-$id.bin")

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
}
