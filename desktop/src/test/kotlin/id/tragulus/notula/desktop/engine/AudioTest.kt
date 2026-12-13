package id.tragulus.notula.desktop.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Notula 0.2.19: pengubah WAV untuk Windows (Media Foundation menulis laju dan kanal asli, lalu diubah ke 16 kHz mono). */
class AudioTest {
    private fun wav(rate: Int, channels: Int, seconds: Double, hz: Double): File {
        val frames = (rate * seconds).toInt()
        val data = ByteBuffer.allocate(frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val v = (sin(2 * PI * hz * i / rate) * 12_000).toInt().toShort()
            repeat(channels) { data.putShort(v) }
        }
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + data.capacity()).put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate)
            .putInt(rate * channels * 2).putShort((channels * 2).toShort()).putShort(16)
        h.put("data".toByteArray()).putInt(data.capacity())
        return File.createTempFile("nada", ".wav").apply { writeBytes(h.array() + data.array()); deleteOnExit() }
    }

    @Test fun stereo48kJadiMono16k() {
        val src = wav(48_000, 2, 2.0, 440.0)
        val dst = File.createTempFile("hasil", ".wav").apply { deleteOnExit() }
        Audio.toMono16k(src, dst)
        assertEquals(2000L, Audio.durationMs(dst))
        val pcm = ByteBuffer.wrap(dst.readBytes(), 44, (dst.length() - 44).toInt()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        var peak = 0
        while (pcm.hasRemaining()) peak = maxOf(peak, abs(pcm.get().toInt()))
        assertTrue("puncak $peak", peak in 10_000..12_500)
    }

    @Test fun mono16kTetapSama() {
        val src = wav(16_000, 1, 1.0, 300.0)
        val dst = File.createTempFile("hasil", ".wav").apply { deleteOnExit() }
        Audio.toMono16k(src, dst)
        assertEquals(1000L, Audio.durationMs(dst))
    }
}
