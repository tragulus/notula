package id.tragulus.notula.desktop.engine

import java.io.File
import java.io.RandomAccessFile
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

/**
 * Notula Mac 0.2.14: pemutar WAV 16 kHz mono dengan putar, jeda, dan lompat. Data dibaca bertahap dari berkas
 * (rekaman berjam-jam tidak dimuat utuh ke memori).
 */
class Player(private val wav: File) {
    @Volatile var playing = false
        private set
    @Volatile private var posSample = 0L
    @Volatile private var seekTo = -1L
    private var thread: Thread? = null
    private val totalSamples = ((wav.length() - Audio.HEADER) / 2).coerceAtLeast(0)

    val positionMs: Long get() = posSample * 1000 / Audio.RATE
    val durationMs: Long get() = totalSamples * 1000 / Audio.RATE

    fun toggle() = if (playing) pause() else play()

    fun play() {
        if (playing || totalSamples == 0L) return
        if (posSample >= totalSamples) posSample = 0
        playing = true
        thread = Thread({ run() }, "notula-player").apply { isDaemon = true; start() }
    }

    fun pause() {
        playing = false
        thread?.join(500)
        thread = null
    }

    fun seek(ms: Long) {
        val s = (ms * Audio.RATE / 1000).coerceIn(0, totalSamples)
        if (playing) seekTo = s else posSample = s
    }

    fun close() = pause()

    private fun run() {
        val format = AudioFormat(Audio.RATE.toFloat(), 16, 1, true, false)
        val line: SourceDataLine = runCatching { AudioSystem.getSourceDataLine(format) }.getOrNull() ?: run { playing = false; return }
        try {
            line.open(format, Audio.RATE)
            line.start()
            RandomAccessFile(wav, "r").use { raf ->
                val buf = ByteArray(3_200) // 100 ms
                var base = posSample
                var frameAtBase = line.longFramePosition
                raf.seek(Audio.HEADER + base * 2)
                while (playing) {
                    val s = seekTo
                    if (s >= 0) {
                        seekTo = -1
                        line.flush()
                        base = s
                        frameAtBase = line.longFramePosition
                        raf.seek(Audio.HEADER + s * 2)
                    }
                    val n = raf.read(buf)
                    if (n <= 0) break
                    line.write(buf, 0, n)
                    posSample = (base + (line.longFramePosition - frameAtBase)).coerceIn(0, totalSamples)
                }
                if (playing) {
                    line.drain()
                    posSample = totalSamples
                }
            }
        } finally {
            line.stop()
            line.close()
            playing = false
        }
    }
}
