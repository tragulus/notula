package id.tragulus.notula.desktop.engine

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Notula Mac 0.2.14: audio apa pun (M4A, MP3, WAV, AAC, ...) diubah ke WAV 16 kHz mono 16-bit dengan afconvert bawaan
 * macOS, lalu ditulis ulang dengan kepala WAV 44 byte. Bentuk ini sama dengan rekaman HP, jadi pemotong audio, label
 * pembicara, dan titik simpan Android dapat dipakai langsung.
 */
object Audio {
    const val RATE = 16_000
    const val HEADER = 44

    fun durationMs(wav16k: File): Long = ((wav16k.length() - HEADER).coerceAtLeast(0) / 2) * 1000 / RATE

    fun convertTo16k(input: File, out: File) {
        out.parentFile?.mkdirs()
        if (Platform.isWindows) return convertWindows(input, out)
        if (Platform.isLinux) return convertLinux(input, out)
        val tmp = File(out.parentFile, out.name + ".afc.wav")
        tmp.delete()
        val p = ProcessBuilder("/usr/bin/afconvert", "-f", "WAVE", "-d", "LEI16@16000", "-c", "1", input.absolutePath, tmp.absolutePath)
            .redirectErrorStream(true).start()
        val msg = p.inputStream.bufferedReader().readText()
        val rc = p.waitFor()
        check(rc == 0 && tmp.exists()) { "Berkas tidak dapat dibuka sebagai audio (${msg.trim().take(200)})" }
        try {
            rewriteWithPlainHeader(tmp, out)
        } finally {
            tmp.delete()
        }
    }

    /**
     * Notula 0.3.0 (Linux): ffmpeg bawaan distro membuka M4A/MP3/video; WAV PCM 16-bit dibaca langsung bila ffmpeg tidak
     * terpasang.
     */
    private fun convertLinux(input: File, out: File) {
        val tmp = File(out.parentFile, out.name + ".ff.wav")
        tmp.delete()
        val r = runCatching {
            val p = ProcessBuilder("ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y", "-i", input.absolutePath,
                "-vn", "-ac", "1", "-ar", RATE.toString(), "-c:a", "pcm_s16le", tmp.absolutePath)
                .redirectErrorStream(true).start()
            val msg = p.inputStream.bufferedReader().readText()
            check(p.waitFor() == 0 && tmp.length() > HEADER) { msg.trim().take(200) }
        }
        if (r.isFailure) {
            tmp.delete()
            if (input.extension.equals("wav", ignoreCase = true) && runCatching { toMono16k(input, out) }.isSuccess) return
            val why = r.exceptionOrNull()?.let { if (it is java.io.IOException) "ffmpeg tidak terpasang; pasang dengan: sudo apt install ffmpeg" else it.message }
            error("Berkas tidak dapat dibuka sebagai audio ($why)")
        }
        try {
            toMono16k(tmp, out)
        } finally {
            tmp.delete()
        }
    }

    /**
     * Notula 0.2.19 (Windows): pembantu notula-decode (Media Foundation bawaan Windows: M4A/AAC, MP3, WAV, WMA, video)
     * menulis WAV PCM 16-bit pada laju dan kanal aslinya; lalu diubah ke 16 kHz mono di sini.
     */
    private fun convertWindows(input: File, out: File) {
        val exe = NativeLibs.dir?.let { File(it, Platform.exeName("notula-decode")) }?.takeIf { it.isFile }
            ?: error("Pengubah audio (notula-decode) tidak ada di app ini")
        val tmp = File(out.parentFile, out.name + ".mf.wav")
        tmp.delete()
        val p = ProcessBuilder(exe.absolutePath, input.absolutePath, tmp.absolutePath).redirectErrorStream(true).start()
        val msg = p.inputStream.bufferedReader().readText()
        val rc = p.waitFor()
        if (rc != 0 || !tmp.exists()) {
            tmp.delete()
            // WAV PCM 16-bit tetap bisa dibaca langsung bila Media Foundation tidak ada (mis. Windows N tanpa Media Feature Pack).
            if (input.extension.equals("wav", ignoreCase = true) && runCatching { toMono16k(input, out) }.isSuccess) return
            error("Berkas tidak dapat dibuka sebagai audio (${msg.trim().take(200)})")
        }
        try {
            toMono16k(tmp, out)
        } finally {
            tmp.delete()
        }
    }

    /**
     * WAV PCM 16-bit laju/kanal apa pun -> WAV 16 kHz mono berkepala 44 byte. Kanal dirata-rata; laju diturunkan dengan
     * rata-rata jendela (penyaring lolos-rendah sederhana) lalu interpolasi, cukup untuk ucapan.
     */
    fun toMono16k(src: File, dst: File) {
        RandomAccessFile(src, "r").use { raf ->
            raf.seek(12)
            var channels = 1
            var rate = RATE
            var bits = 16
            var dataStart = -1L
            var dataLen = 0L
            while (raf.filePointer + 8 <= raf.length()) {
                val id = ByteArray(4).also { raf.readFully(it) }.toString(Charsets.US_ASCII)
                val len = Integer.toUnsignedLong(Integer.reverseBytes(raf.readInt()))
                if (id == "fmt ") {
                    val f = ByteArray(len.toInt().coerceAtMost(64)).also { raf.readFully(it) }
                    val b = ByteBuffer.wrap(f).order(ByteOrder.LITTLE_ENDIAN)
                    channels = b.getShort(2).toInt().coerceAtLeast(1)
                    rate = b.getInt(4)
                    bits = b.getShort(14).toInt()
                    raf.seek(raf.filePointer - f.size + len + (len and 1))
                } else if (id == "data") {
                    dataStart = raf.filePointer
                    dataLen = minOf(len, raf.length() - dataStart)
                    break
                } else raf.seek(raf.filePointer + len + (len and 1))
            }
            check(dataStart > 0) { "WAV hasil konversi tidak berisi data audio" }
            check(bits == 16) { "Format audio $bits-bit belum didukung" }
            check(rate in 4_000..384_000) { "Laju sampel $rate tidak wajar" }
            val frameBytes = 2 * channels
            val frames = dataLen / frameBytes
            val ratio = rate.toDouble() / RATE
            val outFrames = (frames / ratio).toLong()
            val part = File(dst.parentFile, dst.name + ".part")
            raf.seek(dataStart)
            val inBuf = ByteArray(frameBytes * 65_536)
            // Sampel mono masukan yang masih diperlukan (jendela bergeser).
            var window = FloatArray(0)
            var windowStart = 0L
            var readFrames = 0L
            fun ensure(upTo: Long) {
                while (readFrames < minOf(upTo, frames)) {
                    val want = minOf(65_536L, frames - readFrames).toInt()
                    raf.readFully(inBuf, 0, want * frameBytes)
                    val sb = ByteBuffer.wrap(inBuf, 0, want * frameBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val mono = FloatArray(want) {
                        var acc = 0f
                        repeat(channels) { acc += sb.get() }
                        acc / channels / 32768f
                    }
                    window = window + mono
                    readFrames += want
                }
            }
            part.outputStream().buffered(1 shl 20).use { out ->
                out.write(header(outFrames * 2))
                val half = ratio / 2
                val obuf = ByteBuffer.allocate(2 * 8192).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until outFrames) {
                    val center = i * ratio
                    // Menurunkan laju: rata-rata sampel dalam [center−ratio/2, center+ratio/2]. Laju sama atau dinaikkan:
                    // interpolasi linear antara dua sampel terdekat.
                    val down = ratio > 1.0 + 1e-9
                    val lo = if (down) maxOf(0L, kotlin.math.ceil(center - half).toLong()) else kotlin.math.floor(center).toLong().coerceIn(0L, frames - 1)
                    val hi = if (down) minOf(frames - 1, kotlin.math.floor(center + half).toLong()) else minOf(frames - 1, lo + 1)
                    ensure(hi + 1)
                    // Buang sampel yang sudah lewat agar memori tetap kecil.
                    if (lo - windowStart > 131_072) {
                        val drop = (lo - windowStart).toInt()
                        window = window.copyOfRange(drop, window.size)
                        windowStart += drop
                    }
                    val v = if (down) {
                        var acc = 0f
                        var n = 0
                        var k = lo
                        while (k <= hi) { acc += window[(k - windowStart).toInt()]; n++; k++ }
                        if (n > 0) acc / n else 0f
                    } else {
                        val t = (center - lo).toFloat()
                        val a0 = window[(lo - windowStart).toInt()]
                        val a1 = window[(hi - windowStart).toInt()]
                        a0 + (a1 - a0) * t
                    }
                    obuf.putShort((v * 32767f).coerceIn(-32768f, 32767f).toInt().toShort())
                    if (!obuf.hasRemaining()) { out.write(obuf.array(), 0, obuf.position()); obuf.clear() }
                }
                out.write(obuf.array(), 0, obuf.position())
            }
            check(part.renameTo(dst) || (dst.delete() && part.renameTo(dst))) { "Gagal menyimpan audio" }
        }
    }

    /** Salin isi chunk "data" ke WAV baru berkepala 44 byte (afconvert menambah chunk seperti FLLR). */
    private fun rewriteWithPlainHeader(src: File, dst: File) {
        RandomAccessFile(src, "r").use { raf ->
            raf.seek(12)
            var dataStart = -1L
            var dataLen = 0L
            while (raf.filePointer + 8 <= raf.length()) {
                val id = ByteArray(4).also { raf.readFully(it) }.toString(Charsets.US_ASCII)
                val len = Integer.toUnsignedLong(Integer.reverseBytes(raf.readInt()))
                if (id == "data") {
                    dataStart = raf.filePointer
                    dataLen = minOf(len, raf.length() - dataStart)
                    break
                }
                raf.seek(raf.filePointer + len + (len and 1))
            }
            check(dataStart > 0) { "WAV hasil konversi tidak berisi data audio" }
            val part = File(dst.parentFile, dst.name + ".part")
            part.outputStream().buffered(1 shl 20).use { out ->
                out.write(header(dataLen))
                raf.seek(dataStart)
                val buf = ByteArray(1 shl 20)
                var left = dataLen
                while (left > 0) {
                    val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    left -= n
                }
            }
            check(part.renameTo(dst) || (dst.delete() && part.renameTo(dst))) { "Gagal menyimpan audio" }
        }
    }

    fun header(dataLen: Long): ByteArray = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt((36 + dataLen).toInt()); put("WAVE".toByteArray())
        put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(RATE); putInt(RATE * 2)
        putShort(2); putShort(16)
        put("data".toByteArray()); putInt(dataLen.toInt())
    }.array()

    /** Baca [n] sampel mulai [startSample] sebagai float -1..1. */
    fun readFloat(raf: RandomAccessFile, startSample: Long, n: Int): FloatArray {
        val bytes = ByteArray(n * 2)
        raf.seek(HEADER + startSample * 2)
        raf.readFully(bytes)
        val sb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(n) { sb.get() / 32768f }
    }
}
