package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.data.db.DatabaseRename
import com.nousfercorp.triferNoter.data.db.DatabaseRename.NEW_NAME
import com.nousfercorp.triferNoter.data.db.DatabaseRename.OLD_NAME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Rekaman lama harus tetap terbaca sesudah berkas basis data berganti nama, termasuk bila prosesnya mati di tengah. */
class DatabaseRenameTest {
    @get:Rule val tmp = TemporaryFolder()

    private val suffixes = listOf("", "-wal", "-shm")
    private fun put(name: String) = suffixes.forEach { File(tmp.root, name + it).writeText("$name$it") }
    private fun files() = tmp.root.listFiles().orEmpty().associate { it.name to it.readText() }
    private val oldSet = suffixes.associate { OLD_NAME + it to OLD_NAME + it }
    private val movedSet = suffixes.associate { NEW_NAME + it to OLD_NAME + it }

    @Test fun `pemasangan baru langsung memakai nama baru`() {
        assertEquals(NEW_NAME, DatabaseRename.migrate(tmp.root))
        assertTrue(files().isEmpty())
    }

    @Test fun `basis data lama pindah bersama wal`() {
        put(OLD_NAME)
        File(tmp.root, "$OLD_NAME.lck").createNewFile()
        assertEquals(NEW_NAME, DatabaseRename.migrate(tmp.root))
        assertEquals(movedSet, files())
        assertEquals(NEW_NAME, DatabaseRename.migrate(tmp.root))
        assertEquals(movedSet, files())
    }

    @Test fun `mati di titik mana pun lalu dilanjutkan`() {
        for (done in 0..2) {
            tmp.root.listFiles()!!.forEach { it.delete() }
            put(OLD_NAME)
            // Keadaan berkas bila proses mati sesudah [done] berkas dipindah, menurut urutan pemindahan sebenarnya.
            val order = ArrayList<Pair<File, File>>()
            DatabaseRename.migrate(tmp.root, rename = { a, b -> order += a to b; a.renameTo(b) })
            order.drop(done).asReversed().forEach { (a, b) -> assertTrue(b.renameTo(a)) }
            assertTrue(File(tmp.root, OLD_NAME).exists())
            assertEquals(NEW_NAME, DatabaseRename.migrate(tmp.root))
            assertEquals("mati sesudah $done berkas", movedSet, files())
        }
    }

    @Test fun `gagal di langkah mana pun tetap memakai berkas lama yang utuh`() {
        for (failAt in 0..2) {
            tmp.root.listFiles()!!.forEach { it.delete() }
            put(OLD_NAME)
            var n = 0
            val name = DatabaseRename.migrate(tmp.root, rename = { a, b -> if (n++ == failAt) false else a.renameTo(b) })
            assertEquals(OLD_NAME, name)
            assertEquals("gagal di langkah $failAt", oldSet, files())
        }
    }

    @Test fun `bila keduanya ada, tidak ada yang ditimpa`() {
        put(OLD_NAME)
        put(NEW_NAME)
        val before = files()
        assertEquals(NEW_NAME, DatabaseRename.migrate(tmp.root))
        assertEquals(before, files())
    }
}
