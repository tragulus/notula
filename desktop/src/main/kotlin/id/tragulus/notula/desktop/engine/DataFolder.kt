package id.tragulus.notula.desktop.engine

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Kerani 0.3.7 (Windows): data dipindah keluar dari folder pemasangan.
 *
 * Sampai 0.3.4 data disimpan di %LOCALAPPDATA%\Notula, folder yang sama dengan tempat penginstal memasang aplikasi.
 * Penginstal jpackage menghapus seluruh folder pemasangan saat versi lama dicopot, juga saat ditimpa versi baru, jadi
 * rekaman ikut terhapus. Sekarang data ada di %LOCALAPPDATA%\KeraniData, dan data lama dipindahkan sekali saat dibuka.
 */
internal object DataFolder {
    /** Isi folder lama yang merupakan data (selebihnya berkas program Notula lama). */
    private val entries = listOf("library", "sampah", "rekam", "models", "sinkron.json", "kamus.txt", "Logs")

    /**
     * Pindahkan data dari [old] ke [new] dan kembalikan folder yang harus dipakai. Yang sudah ada di [new] tidak ditimpa.
     * Bila satu saja gagal dipindah, semuanya dikembalikan dan [old] tetap dipakai, supaya data tidak terbelah dua.
     */
    fun resolve(old: File, new: File, move: (File, File) -> Unit = ::rename): File {
        val pending = entries.flatMap { name -> plan(File(old, name), File(new, name)) }
        if (pending.isEmpty()) return new
        val started = entries.any { File(new, it).exists() }
        val done = ArrayList<Pair<File, File>>()
        try {
            for ((from, to) in pending) {
                to.parentFile.mkdirs()
                move(from, to)
                done += from to to
            }
        } catch (e: Exception) {
            done.asReversed().forEach { (from, to) -> runCatching { move(to, from) } }
            System.err.println("[data] pindah data gagal: $e")
            // Data Kerani sudah ada: folder baru tetap dipakai, sisa di folder lama dicoba lagi lain kali.
            return if (started) new else old
        }
        return new
    }

    /** Berkas atau folder yang belum ada di tujuan. Folder yang ada di dua sisi digabung satu tingkat ke dalam. */
    private fun plan(from: File, to: File): List<Pair<File, File>> = when {
        !from.exists() -> emptyList()
        !to.exists() -> listOf(from to to)
        from.isDirectory && to.isDirectory && from.name != "Logs" ->
            from.listFiles().orEmpty().map { it to File(to, it.name) }.filter { (_, t) -> !t.exists() }
        else -> emptyList()
    }

    private fun rename(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE)
    }
}
