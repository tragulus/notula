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
