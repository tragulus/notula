package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.asr.downloadGz
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.Executors
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

/** Unduhan model .gz: aplikasi yang mati di tengah jalan tidak boleh membuat percobaan berikutnya gagal terus. */
class ModelDownloadTest {
    @get:Rule val tmp = TemporaryFolder()

    private val model = ByteArray(400_000) { (it * 31 % 251 xor (it / 977)).toByte() }
    private val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(model) } }.toByteArray()
    private val ranges = Collections.synchronizedList(ArrayList<String?>())
    private var sendTotal = true
    private val pool = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = pool
        createContext("/m.gz") { ex ->
            val range = ex.requestHeaders.getFirst("Range")
            ranges += range
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            if (range != null && from >= gz.size) {
                if (sendTotal) ex.responseHeaders.add("Content-Range", "bytes */${gz.size}")
                ex.sendResponseHeaders(416, -1)
                ex.close()
            } else {
                ex.sendResponseHeaders(if (range != null) 206 else 200, (gz.size - from).toLong())
                ex.responseBody.use { it.write(gz, from, gz.size - from) }
            }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}/m.gz"
    private lateinit var target: File
    private lateinit var part: File

    @Before fun paths() {
        target = File(tmp.root, "m")
        part = File(tmp.root, "m.gz.part")
    }

    @After fun stop() {
        server.stop(0)
        pool.shutdownNow()
    }

    private fun assertInstalled() {
        assertArrayEquals(model, target.readBytes())
        assertFalse(part.exists())
    }

    @Test fun `unduhan lengkap yang belum sempat dibuka langsung dipakai`() {
        part.writeBytes(gz)
        downloadGz(url, target)
        assertEquals(listOf<String?>("bytes=${gz.size}-"), ranges)
        assertInstalled()
    }

    @Test fun `server tanpa ukuran total, unduhan diulang dari awal`() {
        sendTotal = false
        part.writeBytes(gz)
        downloadGz(url, target)
        assertEquals(listOf("bytes=${gz.size}-", null), ranges)
        assertInstalled()
    }

    @Test fun `sisa yang lebih besar dari berkas di server diulang dari awal`() {
        part.writeBytes(gz + ByteArray(9))
        downloadGz(url, target)
        assertInstalled()
    }

    @Test fun `sisa sebagian dilanjutkan`() {
        part.writeBytes(gz.copyOf(1_000))
        downloadGz(url, target)
        assertEquals(listOf<String?>("bytes=1000-"), ranges)
        assertInstalled()
    }

    @Test fun `isi rusak dibuang lalu percobaan berikutnya berhasil`() {
        part.writeBytes(ByteArray(gz.size) { 1 })
        assertTrue(runCatching { downloadGz(url, target) }.isFailure)
        assertFalse(target.exists())
        downloadGz(url, target)
        assertInstalled()
    }

    @Test fun `dua permintaan bersamaan hanya mengunduh sekali`() {
        List(2) { thread { downloadGz(url, target) } }.forEach { it.join() }
        assertEquals(1, ranges.size)
        assertInstalled()
    }
}
