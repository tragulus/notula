package id.tragulus.notula.core

import id.tragulus.notula.core.sync.GlossaryTerm
import id.tragulus.notula.core.sync.PairingInfo
import id.tragulus.notula.core.sync.SyncBook
import id.tragulus.notula.core.sync.SyncClient
import id.tragulus.notula.core.sync.SyncLogic
import id.tragulus.notula.core.sync.SyncServer
import id.tragulus.notula.core.sync.SyncStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Notula 0.3.0: sinkron HP–komputer di satu mesin lewat 127.0.0.1. */
class SyncTest {
    private class MemStore(root: File) : SyncStore {
        override val book = SyncBook(File(root, "sync.json"))
        override val tempDir = File(root, "tmp")
        val docs = LinkedHashMap<String, NotulaDocument>()
        val audios = HashMap<String, File>()
        val audioDir = File(root, "audio").apply { mkdirs() }
        var terms = listOf<GlossaryTerm>()
        val jobs = ArrayList<String>()
        /** Rekaman yang ada tetapi gagal dibaca. */
        val broken = HashSet<String>()
        /** Rekaman yang ada di disk tetapi tidak termuat di pustaka. */
        val unloaded = HashSet<String>()
        override fun ids() = docs.keys.filter { it !in unloaded }
        override fun unreadable(): Set<String> = unloaded
        override fun read(id: String) = if (id in broken) error("rusak") else docs[id]?.takeIf { id !in unloaded }
        override fun audio(id: String) = audios[id]
        override fun busy(id: String) = false
        override fun write(id: String, doc: NotulaDocument, audio: File?) {
            docs[id] = doc
            unloaded.remove(id)
            if (audio != null) { val f = File(audioDir, "$id.wav"); audio.copyTo(f, overwrite = true); audios[id] = f }
        }
        override fun delete(id: String) { docs.remove(id); audios.remove(id)?.delete() }
        override fun glossary() = terms
        override fun mergeGlossary(terms: List<GlossaryTerm>) { this.terms = SyncLogic.union(this.terms, terms) }
        override fun requestJob(id: String, kind: String): String { jobs += "$id:$kind"; return "Masuk antrean" }
    }

    private fun doc(title: String, text: String) = NotulaDocument(
        meta = RecordingMeta(title = title, createdAtEpochMs = 1000, durationMs = 5000),
        segments = listOf(TranscriptSegment(0, 1000, text)),
    )

    @Test
    fun pairSyncConflictDeleteAndWrongKey() {
        val root = Files.createTempDirectory("sinkron").toFile()
        val desk = MemStore(File(root, "desk"))
        val phone = MemStore(File(root, "hp"))
        val server = SyncServer(desk, { "Mac Uji" }, { })
        try {
            desk.docs["d1"] = doc("Rapat komputer", "halo dari komputer")
            phone.docs["p1"] = doc("Rapat HP", "halo dari HP")
            val wav = File(root, "a.wav").apply { writeBytes(ByteArray(3 * 1024 * 1024 + 17) { (it % 251).toByte() }) }
            phone.audios["p1"] = wav
            phone.terms = listOf(GlossaryTerm("BRIN", listOf("brin")))
            desk.terms = listOf(GlossaryTerm("Kukang", listOf("kukan")))

            val qr = server.newPairing()
            val info = PairingInfo.parse(qr.toText())!!.let { PairingInfo(it.deskId, it.name, listOf("127.0.0.1"), it.port, it.key) }
            val client = SyncClient(phone, "HP Uji") { }
            val r1 = client.pair(info)
            assertEquals(1, r1.pulled); assertEquals(1, r1.pushed)
            assertEquals("halo dari HP", desk.docs["p1"]!!.segments[0].text)
            assertEquals(wav.length(), desk.audios["p1"]!!.length())
            assertTrue(desk.audios["p1"]!!.readBytes().contentEquals(wav.readBytes()))
            assertEquals("halo dari komputer", phone.docs["d1"]!!.segments[0].text)
            assertEquals(2, phone.terms.size); assertEquals(2, desk.terms.size)
            assertEquals(1, desk.book.peers().size)

            // Tidak ada perubahan: tidak ada yang dikirim.
            val r2 = client.sync()
            assertEquals(0, r2.pulled + r2.pushed + r2.deleted + r2.conflicts)

            // Satu sisi berubah.
            Thread.sleep(5)
            desk.docs["d1"] = doc("Rapat komputer", "diubah di komputer")
            val r3 = client.sync()
            assertEquals(1, r3.pulled)
            assertEquals("diubah di komputer", phone.docs["d1"]!!.segments[0].text)

            // Kedua sisi berubah: yang terbaru menang, versi lain jadi salinan.
            phone.docs["d1"] = doc("Rapat komputer", "versi HP")
            client.sync() // HP saja yang berubah → terkirim
            assertEquals("versi HP", desk.docs["d1"]!!.segments[0].text)
            phone.docs["d1"] = doc("Rapat komputer", "HP lagi")
            SyncLogicHelper.touch(phone, "d1")
            Thread.sleep(20)
            desk.docs["d1"] = doc("Rapat komputer", "komputer lagi")
            val r4 = client.sync()
            assertEquals(1, r4.conflicts)
            assertEquals("komputer lagi", phone.docs["d1"]!!.segments[0].text)
            assertNotNull(phone.docs.values.firstOrNull { it.segments[0].text == "HP lagi" && it.meta.title.contains("salinan") })
            client.sync()
            assertNotNull(desk.docs.values.firstOrNull { it.segments[0].text == "HP lagi" })

            // Hapus di HP → terhapus di komputer.
            phone.delete("p1")
            val r5 = client.sync()
            assertEquals(1, r5.deleted)
            assertNull(desk.docs["p1"])

            // Permintaan proses dari HP.
            phone.book.addJob("d1", "catatan")
            client.sync()
            assertEquals(listOf("d1:catatan"), desk.jobs)

            // Kunci salah ditolak.
            val bad = MemStore(File(root, "asing"))
            bad.book.pairing = PairingInfo(info.deskId, info.name, info.hosts, info.port, ByteArray(32))
            val failed = runCatching { SyncClient(bad, "Asing") { }.sync() }
            assertTrue(failed.isFailure)
        } finally {
            server.stop()
            root.deleteRecursively()
        }
    }

    /** Pasangkan HP dan komputer uji, sinkron sekali, lalu jalankan [block] dengan klien yang siap dipakai. */
    private fun paired(block: (desk: MemStore, phone: MemStore, client: SyncClient) -> Unit) {
        val root = Files.createTempDirectory("sinkron").toFile()
        val desk = MemStore(File(root, "desk"))
        val phone = MemStore(File(root, "hp"))
        val server = SyncServer(desk, { "Mac Uji" }, { })
        try {
            for (id in listOf("a", "b")) phone.docs[id] = doc("Rapat $id", "isi $id")
            val info = server.newPairing().let { PairingInfo(it.deskId, it.name, listOf("127.0.0.1"), it.port, it.key) }
            val client = SyncClient(phone, "HP Uji") { }
            assertEquals(2, client.pair(info).pushed)
            block(desk, phone, client)
        } finally {
            server.stop()
            root.deleteRecursively()
        }
    }

    /** 0.3.4: gagal dibaca di satu perangkat bukan berarti dihapus. */
    @Test
    fun unreadableIsNeverDeletedElsewhere() = paired { desk, phone, client ->
        desk.broken += "a"
        assertEquals(0, client.sync().deleted)
        assertNotNull(phone.docs["a"]); assertNotNull(desk.docs["a"])
        desk.broken.clear()

        phone.broken += "a"
        val r = client.sync()
        assertEquals(0, r.deleted + r.pulled)
        assertNotNull(phone.docs["a"]); assertNotNull(desk.docs["a"])
        phone.broken.clear()
        assertEquals(0, client.sync().let { it.deleted + it.pulled + it.pushed + it.conflicts })

        // Berkas di komputer rusak sampai tidak termuat: dipulihkan dari HP, bukan dihapus di HP.
        desk.unloaded += "a"
        val healed = client.sync()
        assertEquals(0, healed.deleted); assertEquals(1, healed.pushed)
        assertEquals("isi a", desk.read("a")!!.segments[0].text)
        assertNotNull(phone.docs["a"])

        // Penghapusan sungguhan tetap diteruskan ke dua arah.
        desk.delete("a")
        assertEquals(1, client.sync().deleted)
        assertNull(phone.docs["a"]); assertNotNull(phone.docs["b"])
        phone.delete("b")
        assertEquals(1, client.sync().deleted)
        assertNull(desk.docs["b"])
    }

    /** Batu nisan keliru dari versi lama dicabut bila rekamannya ternyata masih ada. */
    @Test
    fun wrongTombstoneIsRemoved() = paired { desk, phone, client ->
        desk.book.reconcile(setOf("b"))
        assertTrue("a" in desk.book.tombstones())
        desk.unloaded += "a"
        assertEquals(0, client.sync().deleted)
        assertNotNull(phone.docs["a"])
        assertTrue("a" !in desk.book.tombstones())
    }

    /** Rekaman yang dikembalikan dari Sampah setelah penghapusannya tersinkron muncul lagi di kedua perangkat. */
    @Test
    fun restoredFromTrashComesBack() = paired { desk, phone, client ->
        val a = phone.docs["a"]!!; val b = desk.docs["b"]!!
        phone.delete("a"); desk.delete("b")
        assertEquals(2, client.sync().deleted)
        assertNull(desk.docs["a"]); assertNull(phone.docs["b"])
        phone.docs["a"] = a
        assertEquals(0, client.sync().deleted)
        desk.docs["b"] = b
        assertEquals(0, client.sync().deleted)
        assertNotNull(desk.docs["a"]); assertNotNull(phone.docs["b"]); assertNotNull(phone.docs["a"])
    }

    /** Tanda koreksi ikut tersinkron. */
    @Test
    fun editedFlagSyncs() = paired { desk, phone, client ->
        phone.docs["a"] = phone.docs["a"]!!.let { d -> d.copy(segments = d.segments.map { it.copy(text = "isi benar", edited = true) }) }
        assertEquals(1, client.sync().pushed)
        assertTrue(desk.docs["a"]!!.segments[0].edited)
        assertEquals(0, client.sync().let { it.pushed + it.pulled + it.conflicts })
    }

    @Test
    fun pairingTextRoundTrip() {
        val p = PairingInfo("abc-1", "Mac Tuan", listOf("192.168.1.5", "10.0.0.2"), 47321, ByteArray(32) { it.toByte() })
        val q = PairingInfo.parse(p.toText())!!
        assertEquals("Mac Tuan", q.name); assertEquals(listOf("192.168.1.5", "10.0.0.2"), q.hosts)
        assertTrue(q.key.contentEquals(p.key))
        assertNull(PairingInfo.parse("https://contoh"))
    }
}

private object SyncLogicHelper {
    /** Catat sidik baru HP sekarang, agar cap waktunya lebih tua dari perubahan komputer sesudahnya. */
    fun touch(store: SyncStore, id: String) { SyncLogic.item(store, id) }
}
