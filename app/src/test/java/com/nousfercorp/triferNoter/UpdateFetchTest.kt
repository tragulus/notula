package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.update.AppUpdate
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress

/** Kerani 0.3.8: unduhan pembaruan yang terputus dilanjutkan, bukan diulang dari awal. */
class UpdateFetchTest {
    private val data = ByteArray(700_000) { (it * 31 % 251).toByte() }
    private val ranges = ArrayList<String?>()
    private var cutFirst = false
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/a.apk") { ex ->
            val range = ex.requestHeaders.getFirst("Range")
            ranges += range
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            ex.sendResponseHeaders(if (range != null) 206 else 200, (data.size - from).toLong())
            if (cutFirst && ranges.size == 1) {
                // Putus di tengah: sebagian terkirim, lalu sambungan ditutup.
                ex.responseBody.write(data, from, 300_000); ex.responseBody.flush()
                runCatching { ex.close() }
            } else {
                ex.responseBody.use { it.write(data, from, data.size - from) }
            }
        }
        start()
    }
    private val part = File.createTempFile("kerani", ".part").apply { delete() }
    private val url = "http://127.0.0.1:${server.address.port}/a.apk"

    @After fun stop() { server.stop(0); part.delete() }

    private fun fetch() = runBlocking { AppUpdate.fetch(url, data.size.toLong(), part, "uji", {}, waitMs = 1) }

    @Test fun `sisa unduhan dilanjutkan`() {
        part.writeBytes(data.copyOf(250_000))
        fetch()
        assertEquals(listOf<String?>("bytes=250000-"), ranges)
        assertArrayEquals(data, part.readBytes())
    }

    @Test fun `koneksi putus dicoba lagi dan hasilnya utuh`() {
        cutFirst = true
        fetch()
        assertEquals(2, ranges.size)
        assertArrayEquals(data, part.readBytes())
    }

    @Test fun `sisa yang kebesaran dibuang`() {
        part.writeBytes(ByteArray(data.size + 5))
        fetch()
        assertEquals(listOf<String?>(null), ranges)
        assertArrayEquals(data, part.readBytes())
    }
}
