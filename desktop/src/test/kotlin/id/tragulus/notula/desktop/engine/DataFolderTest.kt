package id.tragulus.notula.desktop.engine

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory

/** Kerani 0.3.7: data Notula di Windows pindah keluar dari folder pemasangan tanpa ada yang hilang atau tertimpa. */
class DataFolderTest {
    private val base = createTempDirectory("kerani-data").toFile()
    private val old = File(base, "Notula")
    private val new = File(base, "KeraniData")

    @After fun clean() { base.deleteRecursively() }

    private fun put(root: File, path: String, text: String = path) =
        File(root, path).apply { parentFile.mkdirs(); writeText(text) }

    @Test fun `pemasangan baru memakai folder baru`() {
        assertEquals(new, DataFolder.resolve(old, new))
    }

    @Test fun `semua data pindah dan berkas program ditinggal`() {
        val data = listOf("library/a/audio.wav", "library/a/doc.notula", "sampah/b/audio.wav", "rekam/x.pcm", "models/m/model.bin", "sinkron.json", "kamus.txt")
        data.forEach { put(old, it) }
        put(old, "Notula.exe"); put(old, "app/desktop.jar")
        assertEquals(new, DataFolder.resolve(old, new))
        data.forEach { assertEquals(it, File(new, it).readText()); assertFalse(File(old, it).exists()) }
        assertTrue(File(old, "Notula.exe").exists())
        assertFalse(File(new, "app").exists())
    }

    @Test fun `data Kerani tidak tertimpa dan rekaman susulan ikut pindah`() {
        put(new, "library/a/audio.wav", "baru"); put(new, "sinkron.json", "baru")
        put(old, "library/a/audio.wav", "lama"); put(old, "library/c/audio.wav", "susulan"); put(old, "sinkron.json", "lama")
        assertEquals(new, DataFolder.resolve(old, new))
        assertEquals("baru", File(new, "library/a/audio.wav").readText())
        assertEquals("lama", File(old, "library/a/audio.wav").readText())
        assertEquals("susulan", File(new, "library/c/audio.wav").readText())
        assertEquals("baru", File(new, "sinkron.json").readText())
    }

    @Test fun `gagal di tengah mengembalikan semuanya dan tetap memakai folder lama`() {
        put(old, "library/a/audio.wav"); put(old, "rekam/x.pcm")
        val root = DataFolder.resolve(old, new) { from, to ->
            if (from.name == "rekam") throw IOException("sedang dipakai")
            check(from.renameTo(to))
        }
        assertEquals(old, root)
        assertTrue(File(old, "library/a/audio.wav").exists())
        assertFalse(File(new, "library").exists())
    }
}
