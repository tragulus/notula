package id.tragulus.notula.desktop.engine

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Notula 0.3.4: Sampah. Rekaman yang dihapus (di sini atau lewat sinkron dari HP) dipindah utuh ke folder sampah/ dan
 * baru dihapus permanen setelah [KEEP_DAYS] hari.
 */
class TrashBin(private val library: File, private val root: File) {
    class Item(val dir: File, val rec: Recording?, val deletedAt: Long) {
        val title: String get() = rec?.doc?.meta?.title ?: dir.name
        fun daysLeft(now: Long): Int = (((deletedAt + KEEP_MS - now) + DAY_MS - 1) / DAY_MS).toInt().coerceIn(0, KEEP_DAYS)
    }

    /** Pindahkan rekaman ke Sampah. Melempar galat bila gagal; rekaman lalu tetap di pustaka. */
    @Synchronized
    fun put(rec: Recording, now: Long = System.currentTimeMillis()) {
        root.mkdirs()
        val dest = File(root, rec.id).let { if (it.exists()) File(root, "${rec.id}~$now") else it }
        val mark = File(rec.dir, MARK)
        mark.writeText(now.toString())
        try {
            move(rec.dir, dest)
        } catch (e: Exception) {
            mark.delete()
            throw e
        }
        Log.write("sampah", "${rec.id} dipindah ke Sampah")
    }

    @Synchronized
    fun list(): List<Item> = root.listFiles().orEmpty().filter { it.isDirectory }
        .map { Item(it, Library.load(it), deletedAt(it)) }
        .sortedByDescending { it.deletedAt }

    /** Kembalikan ke pustaka. Bila id aslinya sudah dipakai lagi, rekaman mendapat id baru. */
    @Synchronized
    fun restore(item: Item): Recording {
        val id = item.dir.name.substringBefore('~')
        val dest = File(library, id).takeIf { !it.exists() }
            ?: File(library, UUID.randomUUID().toString().substring(0, 8) + "-" + System.currentTimeMillis())
        move(item.dir, dest)
        File(dest, MARK).delete()
        Log.write("sampah", "${dest.name} dikembalikan dari Sampah")
        return Library.load(dest) ?: error("Rekaman tidak terbaca")
    }

    @Synchronized
    fun deleteForever(item: Item) {
        item.dir.deleteRecursively()
        Log.write("sampah", "${item.dir.name} dihapus permanen")
    }

    /** Hapus permanen yang sudah lewat [KEEP_DAYS] hari. */
    @Synchronized
    fun purge(now: Long = System.currentTimeMillis()): Int {
        val old = root.listFiles().orEmpty().filter { it.isDirectory && now - deletedAt(it) > KEEP_MS }
        old.forEach { it.deleteRecursively(); Log.write("sampah", "${it.name} dihapus permanen setelah $KEEP_DAYS hari") }
        return old.size
    }

    /** Tanpa catatan waktu yang terbaca, hitungan dimulai dari sekarang (tidak pernah langsung dihapus). */
    private fun deletedAt(dir: File): Long {
        val mark = File(dir, MARK)
        return runCatching { mark.readText().trim().toLong() }.getOrElse {
            System.currentTimeMillis().also { now -> runCatching { mark.writeText(now.toString()) } }
        }
    }

    /** Pindah folder; dicoba beberapa kali karena di Windows audio yang baru berhenti diputar masih terkunci sebentar. */
    private fun move(from: File, to: File) {
        var last: Exception? = null
        repeat(5) { i ->
            if (i > 0) Thread.sleep(150)
            try {
                Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE)
                return
            } catch (e: Exception) { last = e }
        }
        throw last!!
    }

    companion object {
        const val KEEP_DAYS = 30
        private const val DAY_MS = 24L * 3600 * 1000
        const val KEEP_MS = KEEP_DAYS * DAY_MS
        private const val MARK = "dihapus"
    }
}

/** Sampah pustaka Notula di komputer ini. */
val Trash: TrashBin by lazy { TrashBin(Paths.library, File(Paths.root, "sampah")) }
