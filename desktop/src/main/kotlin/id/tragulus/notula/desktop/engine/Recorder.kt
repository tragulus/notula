package id.tragulus.notula.desktop.engine

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine
import kotlin.math.sqrt

/**
 * Notula Mac 0.2.16: rekam langsung dari mikrofon Mac (pil perekam dan ikon bilah menu).
 *
 * Suara ditulis terus ke berkas PCM mentah di ~/Library/Application Support/Notula/rekam/, jadi bila app tertutup atau
 * Mac mati di tengah rekaman, isinya tidak hilang: saat Notula dibuka lagi berkas itu disimpan sebagai rekaman.
 * Saat Berhenti, PCM diberi kepala WAV lalu diimpor ke pustaka seperti berkas audio biasa (diubah ke WAV 16 kHz).
 * macOS meminta izin mikrofon saat pertama merekam (NSMicrophoneUsageDescription di Info.plist).
 */
object Recorder {
    enum class State { IDLE, RECORDING, PAUSED }

    @Volatile var state: State = State.IDLE
        private set
    @Volatile var elapsedMs: Long = 0
        private set
    /** Pesan untuk pengguna (mis. izin mikrofon); null bila tidak ada. */
    @Volatile var warning: String? = null
    @Volatile var startedAt: Long = 0
        private set

    private const val LEVELS = 40
    private val levels = FloatArray(LEVELS)
    private var levelPos = 0

    /** Tingkat suara terakhir (0..1), yang terlama dulu; untuk gelombang di pil perekam. */
    fun levels(): FloatArray = synchronized(levels) { FloatArray(LEVELS) { levels[(levelPos + it) % LEVELS] } }

    val dir: File get() = File(Paths.root, "rekam").apply { mkdirs() }

    private var line: TargetDataLine? = null
    private var out: BufferedOutputStream? = null
    private var pcm: File? = null
    private var rate = 16_000
    private var worker: Thread? = null
    @Volatile private var stopping = false

    private fun open(): Pair<TargetDataLine, Int> {
        var last: Throwable? = null
        for (r in listOf(16_000, 48_000, 44_100)) {
            val fmt = AudioFormat(r.toFloat(), 16, 1, true, false)
            val info = DataLine.Info(TargetDataLine::class.java, fmt)
            if (!AudioSystem.isLineSupported(info)) continue
            try {
                val l = AudioSystem.getLine(info) as TargetDataLine
                l.open(fmt, r / 5 * 2) // penyangga ±200 ms
                return l to r
            } catch (e: Throwable) {
                last = e
            }
        }
        throw IllegalStateException("Mikrofon tidak bisa dibuka" + (last?.message?.let { ": $it" } ?: ". Periksa izin mikrofon di Pengaturan Sistem."))
    }

    @Synchronized
    fun start() {
        if (state != State.IDLE) return
        val (l, r) = open()
        val now = System.currentTimeMillis()
        val f = File(dir, "rekam-$now-$r.pcm")
        line = l
        rate = r
        pcm = f
        out = BufferedOutputStream(FileOutputStream(f), 64 * 1024)
        elapsedMs = 0
        startedAt = now
        warning = null
        stopping = false
        synchronized(levels) { levels.fill(0f) }
        l.start()
        state = State.RECORDING
        Log.write("rekam", "mulai: $r Hz, ${l.format}")
        // 0.2.17: transkrip live seperti di HP.
        runCatching { LiveTranscript.start(r) }.onFailure { Log.write("live", "tidak bisa mulai: ${it.message}") }
        worker = Thread({ loop(l, r) }, "notula-rekam").apply { isDaemon = true; start() }
    }

    private fun loop(l: TargetDataLine, r: Int) {
        val buf = ByteArray(r / 10 * 2) // 100 ms
        var silentMs = 0L
        var heardAnything = false
        while (!stopping) {
            if (state == State.PAUSED) { Thread.sleep(50); continue }
            val n = l.read(buf, 0, buf.size)
            if (n <= 0) { if (stopping) break; Thread.sleep(10); continue }
            if (state == State.PAUSED) continue
            try { out?.write(buf, 0, n) } catch (e: Throwable) { warning = "Gagal menulis rekaman: ${e.message}"; break }
            LiveTranscript.feed(buf, n)
            var sum = 0.0
            var nonZero = false
            val bb = ByteBuffer.wrap(buf, 0, n).order(ByteOrder.LITTLE_ENDIAN)
            val samples = n / 2
            for (i in 0 until samples) {
                val s = bb.getShort(i * 2).toInt()
                if (s != 0) nonZero = true
                sum += s.toDouble() * s
            }
            val rms = sqrt(sum / samples.coerceAtLeast(1)) / 32768.0
            synchronized(levels) {
                levels[levelPos] = (sqrt(rms) * 1.6).toFloat().coerceIn(0f, 1f)
                levelPos = (levelPos + 1) % LEVELS
            }
            elapsedMs += samples * 1000L / r
            if (nonZero) heardAnything = true
            if (!heardAnything) {
                silentMs += samples * 1000L / r
                // macOS memberi data nol bila izin mikrofon ditolak.
                if (silentMs > 3000 && warning == null) {
                    warning = "Tidak ada suara masuk. Izinkan Kerani memakai mikrofon di Pengaturan Sistem > Privasi & Keamanan > Mikrofon."
                }
            } else if (warning?.startsWith("Tidak ada suara") == true) {
                warning = null
            }
        }
    }

    @Synchronized
    fun pause() {
        if (state != State.RECORDING) return
        state = State.PAUSED
        line?.stop()
        line?.flush()
        Log.write("rekam", "jeda pada ${elapsedMs / 1000} dtk")
    }

    @Synchronized
    fun resume() {
        if (state != State.PAUSED) return
        line?.flush()
        line?.start()
        state = State.RECORDING
    }

    fun toggle() = when (state) {
        State.IDLE -> start()
        State.RECORDING -> pause()
        State.PAUSED -> resume()
    }

    /** Berhenti dan kembalikan berkas WAV siap diimpor (null bila tidak sedang merekam atau kosong). */
    @Synchronized
    fun stop(): File? {
        if (state == State.IDLE) return null
        stopping = true
        line?.stop()
        line?.close()
        worker?.join(3000)
        runCatching { out?.flush(); out?.close() }
        state = State.IDLE
        val f = pcm
        line = null; out = null; pcm = null; worker = null
        Log.write("rekam", "berhenti: ${elapsedMs / 1000} dtk")
        return f?.let { finish(it) }
    }

    /** Dipanggil saat app ditutup: tutup berkas; isinya disimpan sebagai rekaman saat Notula dibuka lagi. */
    fun closeForExit() {
        if (state == State.IDLE) return
        stopping = true
        runCatching { line?.stop(); line?.close() }
        runCatching { out?.flush(); out?.close() }
        runCatching { LiveTranscript.cancel() }
    }

    private val nameFormat = SimpleDateFormat("d MMM yyyy HH.mm", Locale.forLanguageTag("id-ID"))

    /** PCM mentah jadi WAV berkepala sesuai laju sampelnya; nama berkas jadi judul rekaman. */
    private fun finish(raw: File): File? {
        val m = Regex("""rekam-(\d+)-(\d+)\.pcm""").find(raw.name)
        val startMs = m?.groupValues?.get(1)?.toLongOrNull() ?: raw.lastModified()
        val r = m?.groupValues?.get(2)?.toIntOrNull() ?: 16_000
        val len = raw.length()
        if (len < r * 2L / 2) { raw.delete(); return null } // kurang dari setengah detik
        val wav = File(dir, "Rekaman ${nameFormat.format(Date(startMs))}.wav")
        wav.delete()
        FileOutputStream(wav).use { o ->
            o.write(header(len, r))
            raw.inputStream().use { it.copyTo(o, 256 * 1024) }
        }
        wav.setLastModified(startMs)
        raw.delete()
        return wav
    }

    private fun header(dataLen: Long, r: Int): ByteArray = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt((36 + dataLen).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        put("WAVE".toByteArray()); put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
        putInt(r); putInt(r * 2); putShort(2); putShort(16)
        put("data".toByteArray()); putInt(dataLen.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }.array()

    /** Rekaman yang terputus (app tertutup, Mac mati) dijadikan WAV untuk diimpor; dipanggil saat app dibuka. */
    fun recoverLeftovers(): List<File> {
        if (state != State.IDLE) return emptyList()
        val leftovers = dir.listFiles().orEmpty().filter { it.name.endsWith(".pcm") }
        val wavs = leftovers.mapNotNull { runCatching { finish(it) }.getOrNull() }
        if (wavs.isNotEmpty()) Log.write("rekam", "memulihkan ${wavs.size} rekaman terputus")
        // WAV yang belum sempat diimpor juga ikut.
        val pending = dir.listFiles().orEmpty().filter { it.extension == "wav" && it !in wavs }
        return wavs + pending
    }

    /** Durasi berkas WAV hasil rekam (untuk uji). */
    fun wavDurationMs(wav: File): Long = RandomAccessFile(wav, "r").use { f ->
        f.seek(24); val r = Integer.reverseBytes(f.readInt())
        (wav.length() - 44) / 2 * 1000 / r.coerceAtLeast(1)
    }
}
