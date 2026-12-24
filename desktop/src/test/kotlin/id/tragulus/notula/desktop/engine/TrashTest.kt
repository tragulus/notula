package id.tragulus.notula.desktop.engine

import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.RecordingMeta
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Notula 0.3.4: Sampah dan pemulihan dokumen yang rusak. */
class TrashTest {
    private val root = Files.createTempDirectory("sampah").toFile()
    private val library = File(root, "library").apply { mkdirs() }
    private val bin = TrashBin(library, File(root, "sampah"))
    private val day = 24L * 3600 * 1000

    @After fun bersih() { root.deleteRecursively() }

    private fun rec(id: String, title: String = id): Recording {
        val dir = File(library, id).apply { mkdirs() }
        File(dir, "audio.wav").writeText("audio $title")
        return Recording(id, dir, NotulaDocument(RecordingMeta(title = title, createdAtEpochMs = 1, durationMs = 1))).also { it.save() }
    }

    @Test
    fun hapusLaluKembalikanUtuh() {
        bin.put(rec("a", "Rapat"))
        assertFalse(File(library, "a").exists())
        val item = bin.list().single()
        assertEquals("Rapat", item.title); assertEquals(30, item.daysLeft(System.currentTimeMillis()))
        val back = bin.restore(item)
        assertEquals("a", back.id); assertEquals("audio Rapat", back.wav.readText())
        assertTrue(bin.list().isEmpty())
        assertEquals(setOf("audio.wav", "doc.notula"), back.dir.list()!!.toSet())
    }

    @Test
    fun idYangDipakaiLagiTidakTertimpa() {
        bin.put(rec("a", "lama"), now = 1000)
        bin.put(rec("a", "baru"), now = 2000)
        assertEquals(listOf("baru", "lama"), bin.list().map { it.title })
        rec("a", "aktif")
        val back = bin.restore(bin.list().first { it.title == "lama" })
        assertNotEquals("a", back.id)
        assertEquals("aktif", Library.load(File(library, "a"))!!.doc.meta.title)
    }

    @Test
    fun hanyaYangLewat30HariDihapusPermanen() {
        val now = System.currentTimeMillis()
        bin.put(rec("lama"), now = now - 31 * day)
        bin.put(rec("baru"), now = now - 29 * day)
        File(File(root, "sampah/tanpa-catatan").apply { mkdirs() }, "doc.notula").writeText("x")
        assertEquals(1, bin.purge(now))
        assertEquals(setOf("baru", "tanpa-catatan"), File(root, "sampah").list()!!.toSet())
    }

    @Test
    fun dokumenRusakTidakDianggapHilang() {
        val r = rec("a", "utuh")
        r.docFile.writeText("bukan zip")
        assertNull(Library.load(r.dir))
        assertEquals(setOf("a"), Library.unloaded(library, emptySet()))
        File(library, "kosong").mkdirs()
        assertEquals(emptySet<String>(), Library.unloaded(library, setOf("a")))

        // Salinan yang belum sempat menggantikan berkas utama dipakai; berkas rusak tetap disimpan.
        val good = rec("b", "salinan")
        good.docFile.copyTo(File(r.dir, "doc.notula.tmp"))
        assertEquals("salinan", Library.load(r.dir)!!.doc.meta.title)
        assertEquals("bukan zip", File(r.dir, "doc.notula.rusak").readText())
        assertEquals("salinan", Library.load(r.dir)!!.doc.meta.title)
    }
}
