package id.tragulus.notula.desktop.engine

import com.nousfercorp.triferNoter.asr.HallucinationFilter
import id.tragulus.notula.core.TranscriptSegment
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.sqrt

/**
 * Notula Mac 0.2.17: transkrip langsung saat merekam, seperti di HP.
 *
 * Suara dari [Recorder] diubah ke 16 kHz lalu dikumpulkan. Utas sendiri memotongnya di jeda bicara (paling lama
 * [MAX_CHUNK_MS]) dan mentranskripnya dengan Whisper model Cepat di GPU Mac, dengan bahasa rapat dari Pengaturan
 * (termasuk otomatis untuk rapat campuran). Bagian yang belum selesai ditampilkan sebagai teks sementara (abu-abu).
 * Perekaman tidak pernah menunggu mesin: bila mesin tertinggal, antrean dikejar kemudian.
 *
 * Setelah Berhenti, [finish] menyelesaikan sisa antrean dan mengembalikan segmen yang disimpan sebagai transkrip
 * rekaman. Bila model belum terpasang atau transkrip live tidak lengkap, Transkrip penuh dijalankan seperti biasa.
 */
object LiveTranscript {
    data class Line(val startMs: Long, val endMs: Long, val text: String)
    enum class Status { OFF, NO_MODEL, LOADING, ACTIVE, ERROR }
    data class Result(val segments: List<TranscriptSegment>, val complete: Boolean)

    @Volatile var status: Status = Status.OFF
        private set
    @Volatile var error: String? = null
        private set
    /** Teks sementara bagian yang sedang diucapkan. */
    @Volatile var partial: String = ""
        private set
    /** Audio (ms) yang menunggu ditranskrip. */
    @Volatile var lagMs: Long = 0
        private set
    /** Naik setiap kali ada perubahan; dibaca UI berkala. */
    @Volatile var version: Int = 0
        private set
    val lines = CopyOnWriteArrayList<Line>()

    private const val RATE = Audio.RATE
    private const val FRAME = RATE / 10 // 100 ms
    private const val MIN_CHUNK_MS = 3_000L
    private const val MAX_CHUNK_MS = 15_000L
    private const val QUIET_TAIL_FRAMES = 5
    private const val PARTIAL_EVERY_MS = 2_000L
    private const val PARTIAL_MIN_MS = 1_500L
    private const val IDLE_FLUSH_MS = 1_500L

    private val lock = Object()
    private var buf = ShortArray(RATE * 30)
    private var bufLen = 0
    private var bufStart = 0L // indeks sampel mutlak buf[0]
    @Volatile private var lastFeedAt = 0L

    private var srcRate = RATE
    private var rsPos = 0.0
    private var prevSample = 0
    private var acc = 0
    private var accN = 0

    private var worker: Thread? = null
    @Volatile private var finishing = false
    @Volatile private var cancelled = false
    @Volatile private var whisper: WhisperMac? = null
    @Volatile private var workerOk = false
    private var noiseFloor = 0.004
    private var floorFrame = 0L

    /** Dipanggil saat rekaman mulai; [rate] laju sampel mikrofon. */
    fun start(rate: Int) {
        cancel()
        synchronized(lock) {
            bufLen = 0; bufStart = 0
            srcRate = rate; rsPos = 0.0; prevSample = 0; acc = 0; accN = 0
        }
        lines.clear()
        partial = ""; lagMs = 0; error = null
        finishing = false; cancelled = false; workerOk = false
        noiseFloor = 0.004; floorFrame = 0
        lastFeedAt = System.currentTimeMillis()
        status = if (MacModel.FAST.installed) Status.LOADING else Status.NO_MODEL
        version++
        if (status == Status.NO_MODEL) {
            Log.write("live", "model Cepat belum terpasang; transkrip dibuat setelah rekaman selesai")
            return
        }
        worker = Thread({ run() }, "notula-live").apply { isDaemon = true; start() }
    }

    /** Dari utas perekam: PCM 16-bit little-endian pada laju mikrofon. Hanya menyalin, lalu kembali. */
    fun feed(bytes: ByteArray, n: Int) {
        if (status == Status.OFF || status == Status.NO_MODEL || status == Status.ERROR) return
        synchronized(lock) {
            val samples = n / 2
            for (i in 0 until samples) {
                val s = (bytes[2 * i].toInt() and 0xff) or (bytes[2 * i + 1].toInt() shl 8)
                push(s.toShort().toInt())
            }
            lock.notifyAll()
        }
        lastFeedAt = System.currentTimeMillis()
    }

    /** Ubah ke 16 kHz: 48 kHz dirata-rata tiap 3 sampel, laju lain diinterpolasi linear. */
    private fun push(s: Int) {
        when {
            srcRate == RATE -> append(s)
            srcRate == RATE * 3 -> {
                acc += s; accN++
                if (accN == 3) { append(acc / 3); acc = 0; accN = 0 }
            }
            else -> {
                // Sampel masukan ke-0 dari panggilan ini berada di posisi 0; prevSample di posisi -1.
                val step = srcRate.toDouble() / RATE
                while (rsPos <= 0.0) {
                    val f = rsPos + 1.0 // antara prevSample (0) dan s (1)
                    append((prevSample + (s - prevSample) * f).toInt())
                    rsPos += step
                }
                rsPos -= 1.0
                prevSample = s
            }
        }
    }

    private fun append(v: Int) {
        if (bufLen == buf.size) buf = buf.copyOf(buf.size * 2)
        buf[bufLen++] = v.coerceIn(-32768, 32767).toShort()
    }

    private fun run() {
        val w = try {
            WhisperMac(MacModel.FAST.file().path, gpu = true)
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
            status = Status.ERROR
            version++
            Log.write("live", "gagal memuat model: $error")
            return
        }
        whisper = w
        status = Status.ACTIVE
        version++
        Log.write("live", "mulai, bahasa=${Settings.transcriptLanguage}")
        var lastPartial = 0L
        try {
            while (!cancelled) {
                var pending = ShortArray(0)
                var start = 0L
                var done = false
                synchronized(lock) {
                    if (bufLen == 0 && finishing) done = true
                    else {
                        pending = buf.copyOf(bufLen)
                        start = bufStart
                    }
                }
                if (done) break
                lagMs = pending.size * 1000L / RATE
                var worked = false
                if (pending.isNotEmpty()) {
                    val rms = frameRms(pending)
                    updateNoiseFloor(rms, start)
                    val cut = cutPoint(pending, rms)
                    if (cut > 0) {
                        transcribeChunk(w, pending, cut, start, rms)
                        synchronized(lock) {
                            System.arraycopy(buf, cut, buf, 0, bufLen - cut)
                            bufLen -= cut
                            bufStart += cut
                        }
                        partial = ""
                        version++
                        worked = true
                    } else {
                        val now = System.currentTimeMillis()
                        if (!finishing && pending.size * 1000L / RATE >= PARTIAL_MIN_MS && now - lastPartial >= PARTIAL_EVERY_MS) {
                            lastPartial = now
                            if (hasSpeech(rms, 0, rms.size)) {
                                val segs = w.transcribe(toFloat(pending, pending.size), pending.size, Jobs.threads, audioCtx(pending.size), language = Settings.transcriptLanguage)
                                if (segs != null) {
                                    partial = segs.joinToString(" ") { HallucinationFilter.clean(it.text) }.trim()
                                    version++
                                }
                                worked = true
                            }
                        }
                    }
                }
                if (!worked) synchronized(lock) { if (!finishing && !cancelled) lock.wait(200) }
            }
            workerOk = !cancelled
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
            status = Status.ERROR
            Log.write("live", "gagal: $error")
        } finally {
            whisper = null
            w.close()
            lagMs = 0
            version++
        }
    }

    /** Titik potong (jumlah sampel dari awal antrean), atau 0 bila belum waktunya. */
    private fun cutPoint(p: ShortArray, rms: FloatArray): Int {
        val ms = p.size * 1000L / RATE
        if (finishing) return p.size
        // Rekaman dijeda atau suara berhenti masuk: tuntaskan semuanya.
        if (System.currentTimeMillis() - lastFeedAt >= IDLE_FLUSH_MS) return p.size
        if (ms >= MAX_CHUNK_MS) {
            // Potong di bingkai paling sunyi antara 11 dan 15 detik.
            val from = ((MAX_CHUNK_MS - 4_000) / 100).toInt()
            val to = (MAX_CHUNK_MS / 100).toInt().coerceAtMost(rms.size)
            var best = to - 1
            for (i in from until to) if (rms[i] < rms[best]) best = i
            return ((best + 1) * FRAME).coerceAtMost(p.size)
        }
        if (ms >= MIN_CHUNK_MS && rms.size >= QUIET_TAIL_FRAMES) {
            val quiet = (rms.size - QUIET_TAIL_FRAMES until rms.size).all { rms[it] < quietLevel() }
            if (quiet) return (rms.size - 2) * FRAME
        }
        return 0
    }

    private fun transcribeChunk(w: WhisperMac, p: ShortArray, n: Int, start: Long, rms: FloatArray) {
        val frames = (n + FRAME - 1) / FRAME
        if (!hasSpeech(rms, 0, frames.coerceAtMost(rms.size))) return
        val segs = w.transcribe(toFloat(p, n), n, Jobs.threads, audioCtx(n), language = Settings.transcriptLanguage) ?: return
        val baseMs = start * 1000L / RATE
        val chunkEnd = baseMs + n * 1000L / RATE
        for (s in segs) {
            if (s.noSpeechProb > 0.8f) continue
            val text = HallucinationFilter.clean(s.text)
            if (text.isBlank() || text.all { !it.isLetterOrDigit() }) continue
            lines += Line(baseMs + s.startMs, (baseMs + s.endMs).coerceAtMost(chunkEnd), text)
        }
    }

    private fun audioCtx(n: Int): Int = minOf(1500, (n * 50L / RATE).toInt() + 100)

    private fun toFloat(p: ShortArray, n: Int) = FloatArray(n) { p[it] / 32768f }

    private fun frameRms(p: ShortArray): FloatArray {
        val frames = p.size / FRAME
        return FloatArray(frames) { f ->
            var sum = 0.0
            for (i in f * FRAME until (f + 1) * FRAME) { val v = p[i] / 32768.0; sum += v * v }
            sqrt(sum / FRAME).toFloat()
        }
    }

    /** Lantai derau naik pelan dan turun cepat; dipakai untuk mengenali jeda dan potongan tanpa suara. */
    private fun updateNoiseFloor(rms: FloatArray, start: Long) {
        val first = start / FRAME
        for (i in rms.indices) {
            val abs = first + i
            if (abs < floorFrame) continue
            floorFrame = abs + 1
            val r = rms[i].toDouble()
            noiseFloor = if (r < noiseFloor) noiseFloor * 0.5 + r * 0.5 else noiseFloor * 1.002
            noiseFloor = noiseFloor.coerceIn(0.0005, 0.05)
        }
    }

    private fun quietLevel() = maxOf(noiseFloor * 2.5, 0.004).toFloat()

    private fun hasSpeech(rms: FloatArray, from: Int, to: Int): Boolean {
        val loud = maxOf(noiseFloor * 4, 0.008).toFloat()
        var n = 0
        for (i in from until to) if (rms[i] > loud) n++
        return n >= 3
    }

    /**
     * Selesaikan antrean setelah rekaman berhenti. [complete] true bila seluruh audio sudah ditranskrip live, sehingga
     * Transkrip penuh tidak perlu diulang.
     */
    fun finish(timeoutMs: Long = 60_000L + lagMs * 2): Result {
        val t = worker
        if (t == null) {
            val r = Result(emptyList(), false)
            status = Status.OFF
            return r
        }
        finishing = true
        synchronized(lock) { lock.notifyAll() }
        t.join(timeoutMs.coerceAtMost(20 * 60_000L))
        if (t.isAlive) {
            cancelled = true
            whisper?.abort()
            t.join(5_000)
            Log.write("live", "batas tunggu habis; transkrip penuh dijalankan")
        }
        val complete = workerOk && status == Status.ACTIVE
        val segs = lines.map { TranscriptSegment(it.startMs, it.endMs, it.text, speakerId = null, source = "live") }
        Log.write("live", "selesai: ${segs.size} segmen, lengkap=$complete")
        worker = null
        status = Status.OFF
        partial = ""
        version++
        return Result(segs, complete && segs.isNotEmpty())
    }

    /** Batalkan tanpa menyimpan (app ditutup saat merekam). */
    fun cancel() {
        val t = worker ?: return
        cancelled = true
        whisper?.abort()
        synchronized(lock) { lock.notifyAll() }
        t.join(2_000)
        worker = null
        status = Status.OFF
    }
}
