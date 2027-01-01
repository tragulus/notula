package com.nousfercorp.triferNoter.data.db

import java.io.File

/**
 * Nama berkas basis data pindah dari trifer_noter.db (bawaan Trifer Noter) ke kerani.db. Isinya tidak disentuh, hanya
 * berkasnya yang berganti nama, jadi tidak butuh ruang tambahan.
 *
 * Data terbaru bisa masih berada di berkas "-wal", jadi pendampingnya dipindah dulu dan berkas utama paling akhir:
 * selama berkas utama lama masih ada, pemindahan belum selesai dan dilanjutkan saat aplikasi dibuka lagi.
 * Harus dipanggil sebelum Room membuka basis data.
 */
object DatabaseRename {
    const val OLD_NAME = "trifer_noter.db"
    const val NEW_NAME = "kerani.db"

    private val companions = listOf("-wal", "-journal", "-shm")

    /** Mengembalikan nama yang harus dibuka. Bila pemindahan gagal, nama lama tetap dipakai supaya data tetap terbaca. */
    fun migrate(
        dir: File,
        rename: (File, File) -> Boolean = { a, b -> a.renameTo(b) },
        log: (String) -> Unit = {},
    ): String {
        val old = File(dir, OLD_NAME)
        val new = File(dir, NEW_NAME)
        if (!old.exists()) return NEW_NAME
        if (new.exists()) {
            // Hanya terjadi bila APK lama sempat dipasang lagi sesudah pemindahan. Tidak ada yang ditimpa atau dihapus.
            log("basis data: $OLD_NAME dan $NEW_NAME sama-sama ada, dipakai $NEW_NAME; yang lama dibiarkan")
            return NEW_NAME
        }
        fun move(from: File, to: File) = runCatching { rename(from, to) }.getOrDefault(false)

        val moved = companions.all { s ->
            val from = File(dir, OLD_NAME + s)
            !from.exists() || move(from, File(dir, NEW_NAME + s))
        } && move(old, new)
        if (moved) {
            File(dir, "$OLD_NAME.lck").delete() // berkas kunci Room, kosong
            log("basis data: $OLD_NAME berganti nama jadi $NEW_NAME")
            return NEW_NAME
        }
        // Kembalikan pendamping yang sudah pindah (juga dari percobaan sebelumnya): tanpa -wal, data terbaru hilang.
        val restored = companions.all { s ->
            val to = File(dir, NEW_NAME + s)
            !to.exists() || move(to, File(dir, OLD_NAME + s))
        }
        check(restored) { "Basis data tidak bisa dipindahkan ke $NEW_NAME" }
        log("basis data: gagal berganti nama, tetap memakai $OLD_NAME")
        return OLD_NAME
    }
}
