package id.tragulus.notula.desktop.engine

import id.tragulus.notula.desktop.tr
import com.nousfercorp.triferNoter.asr.ChunkPlanner
import com.nousfercorp.triferNoter.asr.HallucinationFilter
import com.nousfercorp.triferNoter.importer.Checkpoints
import com.nousfercorp.triferNoter.refine.LiveSpan
import com.nousfercorp.triferNoter.refine.SegmentGate
import com.nousfercorp.triferNoter.speakers.SpeakerLabeler
import id.tragulus.notula.core.EditedSegments
import id.tragulus.notula.core.Speaker
import id.tragulus.notula.core.TranscriptSegment
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

enum class JobKind(private val labelId: String, private val labelEn: String) {
    TRANSCRIBE("Transkrip", "Transcription"),
    REFINE("Rapikan", "Refine"),
    SPEAKERS("Kenali pembicara", "Speaker identification"),
    NOTES("Catatan rapat", "Meeting notes");

    /** 0.2.16: mengikuti bahasa antarmuka. */
    val label: String get() = id.tragulus.notula.desktop.tr(labelId, labelEn)
}

/** Keadaan proses yang sedang berjalan; dibaca UI berkala. */
data class JobStatus(
    val recordingId: String,
    val kind: JobKind,
    val phase: String,
    val fraction: Float,
    val etaMs: Long? = null,
)

/**
 * Notula Mac 0.2.14: antrean proses satu per satu (Transkrip, Rapikan, Kenali pembicara). Logika potongan, saringan
 * halusinasi, gerbang segmen, label pembicara, dan titik simpan sama dengan HP. Proses yang terhenti (Batal, app
 * ditutup, Mac mati) dilanjutkan dari titik simpan, tidak mulai dari 0.
 */
object Jobs {
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "notula-proses").apply { isDaemon = true } }
    private val queue = CopyOnWriteArrayList<Pair<Recording, JobKind>>()
    @Volatile var status: JobStatus? = null
        private set
    @Volatile var lastError: String? = null
    @Volatile private var cancelAll = false
    @Volatile private var cancelId: String? = null
    @Volatile private var whisper: WhisperMac? = null
    /** Dipanggil (dari thread proses) setiap kali dokumen sebuah rekaman berubah. */
    @Volatile var onChanged: (Recording) -> Unit = {}

    private const val MAX_CHUNK_SEC = 20f
    private const val MAX_GAP_PASSES = 2
    private const val FULL_AUDIO_CTX = 1500
    private const val AUDIO_CTX_MARGIN = 100
    private const val MIN_SPEECH_FRAMES = 20
    private const val CHECKPOINT_EVERY_MS = 10_000L

    val pending: List<Pair<String, JobKind>> get() = queue.map { it.first.id to it.second }

    fun isBusy(recId: String) = status?.recordingId == recId || queue.any { it.first.id == recId }

    /** Inti CPU berkinerja (P-core) Apple Silicon; cadangan setengah jumlah inti. */
    val threads: Int get() = Platform.threads

    fun enqueue(rec: Recording, kind: JobKind) {
        if (queue.any { it.first.id == rec.id && it.second == kind }) return
        if (status?.recordingId == rec.id && status?.kind == kind) return
        cancelAll = false
        queue += rec to kind
        marker(rec, kind).apply { parentFile.mkdirs(); writeText(kind.name) }
        executor.execute { runNext() }
    }

    fun cancel(recId: String) {
        queue.removeIf { (r, k) -> if (r.id == recId) { marker(r, k).delete(); true } else false }
        if (status?.recordingId == recId) {
            cancelId = recId
            whisper?.abort()
            Notes.abort()
        }
    }

    fun cancelAllJobs() {
        cancelAll = true
        queue.forEach { (r, k) -> marker(r, k).delete() }
        queue.clear()
        status?.let { cancelId = it.recordingId }
        whisper?.abort()
        Notes.abort()
        Log.write("proses", "Hentikan semua proses")
    }

    /** Proses yang berjalan saat app ditutup dilanjutkan otomatis. */
    fun resumeAfterStart(all: List<Recording>) {
        for (r in all) for (k in JobKind.entries) if (marker(r, k).exists()) {
            Log.write("proses", "lanjutkan ${k.label} untuk ${r.id}")
            enqueue(r, k)
        }
    }

    /** Kemajuan tersimpan (0..1) bila proses pernah terhenti di tengah. */
    fun savedFraction(rec: Recording, kind: JobKind): Float = runCatching {
        val f = ckptFile(rec, kind)
        if (!f.exists()) 0f else when (kind) {
            JobKind.SPEAKERS -> Checkpoints.peekSpeakersFraction(f.readBytes())
            JobKind.NOTES -> 0f
            else -> Checkpoints.peekRefineFraction(f.readBytes())
        }
    }.getOrDefault(0f)

    private fun marker(rec: Recording, kind: JobKind) = File(rec.dir, "jalan-${kind.name.lowercase()}")

    private fun ckptFile(rec: Recording, kind: JobKind): File = when (kind) {
        JobKind.TRANSCRIBE -> rec.checkpoint("transkrip")
        JobKind.REFINE -> rec.checkpoint("rapikan-${Settings.refineModel}")
        JobKind.SPEAKERS -> rec.checkpoint("pembicara")
        // Catatan rapat menyimpan hasil per bagian sendiri (catatan-bagian-*.txt), lihat Notes.
        JobKind.NOTES -> rec.checkpoint("catatan")
    }

    private fun runNext() {
        val next = queue.firstOrNull() ?: return
        if (!queue.remove(next)) return
        val (rec, kind) = next
        cancelId = null
        status = JobStatus(rec.id, kind, tr("Menyiapkan…", "Preparing…"), 0f)
        val t0 = System.currentTimeMillis()
        try {
            Log.write("proses", "${kind.label} mulai: ${rec.doc.meta.title} (${rec.id}), ${rec.doc.meta.durationMs / 60_000} menit audio")
            check(kind == JobKind.NOTES || rec.wav.exists()) { "Audio rekaman ini tidak ada" }
            val done = when (kind) {
                JobKind.TRANSCRIBE -> runWhisper(rec, kind, MacModel.FAST)
                JobKind.REFINE -> runWhisper(rec, kind, MacModel.forRefine(Settings.refineModel))
                JobKind.SPEAKERS -> runSpeakers(rec)
                JobKind.NOTES -> Notes.run(
                    rec,
                    ensureModel = { m -> ensureModel(rec, kind, m) },
                    cancelled = { cancelled(rec) },
                    progress = { phase, f -> status = JobStatus(rec.id, kind, phase, f.coerceIn(0f, 1f)) },
                )
            }
            if (done) {
                marker(rec, kind).delete()
                ckptFile(rec, kind).delete()
                Log.write("proses", "${kind.label} selesai dalam ${(System.currentTimeMillis() - t0) / 1000} dtk")
            } else {
                // Batal: titik simpan dipertahankan, jadi bisa dilanjutkan nanti.
                marker(rec, kind).delete()
                Log.write("proses", "${kind.label} dibatalkan; kemajuan disimpan")
            }
        } catch (e: Throwable) {
            marker(rec, kind).delete()
            lastError = "${kind.label} gagal: ${e.message ?: e.javaClass.simpleName}"
            Log.write("proses", "${kind.label} gagal: $e")
        } finally {
            status = null
            onChanged(rec)
        }
    }

    private fun cancelled(rec: Recording) = cancelAll || cancelId == rec.id

    /** Unduh model bila belum ada. Mengembalikan false bila dibatalkan. */
    private fun ensureModel(rec: Recording, kind: JobKind, model: MacModel): Boolean {
        if (model.installed) return true
        Log.write("model", "unduh ${model.id} (±${model.approxBytes / 1_000_000} MB)")
        model.download { done, total ->
            status = JobStatus(rec.id, kind, tr("Mengunduh model ${model.label} ${done / 1_000_000}/${total / 1_000_000} MB", "Downloading model ${model.label} ${done / 1_000_000}/${total / 1_000_000} MB"), (done.toFloat() / total).coerceIn(0f, 1f))
            !cancelled(rec)
        }
        return model.installed
    }

    /** Transkrip (model Cepat) atau Rapikan (model pilihan Pengaturan) dengan whisper.cpp + Metal. */
    private fun runWhisper(rec: Recording, kind: JobKind, model: MacModel): Boolean {
        if (!ensureModel(rec, kind, model)) return false
        status = JobStatus(rec.id, kind, tr("Memuat model…", "Loading model…"), 0f)
        val frameDb = ChunkPlanner.frameDbFromWav(rec.wav)
        val mask = ChunkPlanner.speechMask(frameDb)
        val chunks = ChunkPlanner.plan(frameDb, maxChunkSec = MAX_CHUNK_SEC)
        if (chunks.isEmpty()) error("Tidak ada suara yang bisa ditranskrip")
        val totalAudioMs = chunks.sumOf { ms(it.endFrame) - ms(it.startFrame) }

        // Pembanding untuk gerbang frasa penutup: transkrip yang sudah ada (hasil Transkrip/HP).
        val liveSpans = if (kind == JobKind.REFINE) rec.doc.segments.filter { it.source != "rapikan" }.map { LiveSpan(it.startMs, it.endMs, it.text) } else emptyList()

        val fullWindow = model == MacModel.ACCURATE
        val fresh = ArrayList<Checkpoints.RefineSeg>()
        val ckpt = ckptFile(rec, kind)
        var startChunk = 0
        Checkpoints.decodeRefine(runCatching { ckpt.readBytes() }.getOrDefault(ByteArray(0)))?.let { c ->
            if (c.chunkCount == chunks.size && c.next in 0..chunks.size) {
                startChunk = c.next
                fresh += c.segments
                Log.write("proses", "lanjut dari potongan $startChunk/${chunks.size}, ${fresh.size} segmen tersimpan")
            } else {
                Log.write("proses", "titik simpan tidak cocok (${c.chunkCount} vs ${chunks.size}); mulai dari 0")
            }
        }

        val loadT0 = System.currentTimeMillis()
        val w = WhisperMac(model.file().path, gpu = true)
        whisper = w
        Log.write(
            "proses",
            "model=${model.id} (${model.file().name}, ${model.file().length() / 1_000_000} MB) dimuat ${System.currentTimeMillis() - loadT0} ms; " +
                "utas=$threads; ${chunks.size} potongan; ${w.systemInfo.take(300)}",
        )
        if (cancelled(rec)) w.abort()
        var procAudio = 0L
        var procMs = 0L
        try {
            RandomAccessFile(rec.wav, "r").use { raf ->
                var lastSave = System.currentTimeMillis()
                var lastLog = System.currentTimeMillis()
                for ((i, c) in chunks.withIndex()) {
                    if (i < startChunk) continue
                    if (cancelled(rec)) { save(ckpt, chunks.size, i, fresh); return false }
                    val s = ChunkPlanner.framesToSamples(c.startFrame)
                    val e = ChunkPlanner.framesToSamples(c.endFrame)
                    val covered = ArrayList<LongRange>()
                    val chunkT0 = System.currentTimeMillis()
                    val hasSpeech = ChunkPlanner.countSpeechFrames(mask, c.startFrame, c.endFrame) >= MIN_SPEECH_FRAMES
                    if (hasSpeech && !runRange(raf, w, mask, s, e, covered, fresh, liveSpans, fullWindow)) { save(ckpt, chunks.size, i, fresh); return false }
                    val tried = HashSet<Pair<Int, Int>>()
                    for (pass in 1..(if (hasSpeech) MAX_GAP_PASSES else 0)) {
                        val gaps = ChunkPlanner.findGaps(mask, c.startFrame, c.endFrame, covered).filter { tried.add(it.startFrame to it.endFrame) }
                        if (gaps.isEmpty()) break
                        for (g in gaps) {
                            if (!runRange(raf, w, mask, ChunkPlanner.framesToSamples(g.startFrame), ChunkPlanner.framesToSamples(g.endFrame), covered, fresh, liveSpans, fullWindow)) {
                                save(ckpt, chunks.size, i, fresh); return false
                            }
                        }
                    }
                    procAudio += ms(c.endFrame) - ms(c.startFrame)
                    procMs += System.currentTimeMillis() - chunkT0
                    val p = (i + 1).toFloat() / chunks.size
                    val eta = if (procAudio >= 20_000) ((totalAudioMs * (1 - p)) * procMs / procAudio).toLong() else null
                    status = JobStatus(rec.id, kind, "${kind.label} ${i + 1}/${chunks.size}", p, eta)
                    val now = System.currentTimeMillis()
                    if (now - lastSave >= CHECKPOINT_EVERY_MS) { lastSave = now; save(ckpt, chunks.size, i + 1, fresh) }
                    if (now - lastLog >= 30_000) {
                        lastLog = now
                        Log.write("proses", "${i + 1}/${chunks.size} (${(p * 100).toInt()}%) RTF=${"%.3f".format(procMs.toDouble() / procAudio)} sisa≈${eta?.let { "${it / 60_000} menit" } ?: "?"}")
                    }
                }
            }
        } finally {
            whisper = null
            w.close()
        }
        Log.write("proses", "kecepatan ${kind.label}: audio ${procAudio / 1000} dtk diproses ${procMs / 1000} dtk (RTF ${if (procAudio > 0) "%.3f".format(procMs.toDouble() / procAudio) else "?"})")

        val source = if (kind == JobKind.REFINE) "rapikan" else "live"
        // Notula 0.3.4: segmen yang teksnya dikoreksi pengguna (di HP) dipertahankan, sama seperti di HP.
        val newSegs = fresh.sortedBy { it.startMs }.map { TranscriptSegment(it.startMs, it.endMs, it.text, speakerId = null, source = source) }
        rec.update { doc ->
            // Label pembicara lama dipertahankan menurut tumpang tindih waktu.
            val spans = doc.segments.filter { it.speakerId != null }.map { com.nousfercorp.triferNoter.speakers.SpeakerSpan(it.startMs, it.endMs, it.speakerId!!) }
            val labeled = newSegs.map { s -> if (spans.isEmpty()) s else s.copy(speakerId = SpeakerLabeler.speakerFor(spans, s.startMs, s.endMs)) }
            doc.copy(segments = EditedSegments.merge(doc.segments, labeled))
        }
        return true
    }

    private fun ms(frame: Int): Long = ChunkPlanner.framesToSamples(frame) * 1000L / Audio.RATE

    private fun save(ckpt: File, count: Int, next: Int, fresh: List<Checkpoints.RefineSeg>) {
        runCatching {
            val tmp = File(ckpt.parentFile, ckpt.name + ".tmp")
            tmp.writeBytes(Checkpoints.encodeRefine(Checkpoints.Refine(count, next, fresh.toList())))
            tmp.renameTo(ckpt) || (ckpt.delete() && tmp.renameTo(ckpt))
        }.onFailure { Log.write("proses", "titik simpan gagal: ${it.message}") }
    }

    /** Mengembalikan false bila dibatalkan. */
    private fun runRange(
        raf: RandomAccessFile, w: WhisperMac, mask: BooleanArray, from: Int, to: Int,
        covered: MutableList<LongRange>, fresh: MutableList<Checkpoints.RefineSeg>, liveSpans: List<LiveSpan>, fullWindow: Boolean,
    ): Boolean {
        val len = to - from
        if (len <= 0) return true
        val part = Audio.readFloat(raf, from.toLong(), len)
        // Notula 0.3.4: jendela encoder penuh untuk model Paling teliti (turbo). Dengan jendela pendek turbo mengulang
        // atau mengarang kalimat di akhir potongan (docs/benchmark.md §9); di HP sudah begitu sejak 0.3.3.
        val audioCtx = if (fullWindow) FULL_AUDIO_CTX else minOf(FULL_AUDIO_CTX, (len * 50L / Audio.RATE).toInt() + AUDIO_CTX_MARGIN)
        val segs = w.transcribe(part, len, threads, audioCtx, language = Settings.transcriptLanguage) ?: return false
        val baseMs = from * 1000L / Audio.RATE
        for (s in segs) {
            val absStart = baseMs + s.startMs
            val absEnd = baseMs + s.endMs
            val voiced = ChunkPlanner.countSpeechFrames(mask, (absStart / ChunkPlanner.FRAME_MS).toInt(), (absEnd / ChunkPlanner.FRAME_MS).toInt() + 1)
            val cleaned = HallucinationFilter.clean(s.text)
            val liveSupport = SegmentGate.liveSupports(cleaned, absStart, absEnd, liveSpans)
            val text = SegmentGate.stripUnsupportedStock(cleaned, liveSpans.isNotEmpty(), liveSupport)
            if (!SegmentGate.accept(text, voiced, liveSpans.isNotEmpty(), liveSupport)) continue
            val mid = (absStart + absEnd) / 2
            if (covered.any { mid in it }) continue
            fresh += Checkpoints.RefineSeg(absStart, absEnd, text)
            covered += absStart..absEnd
        }
        return true
    }

    /** Kenali pembicara dengan sherpa-onnx (pyannote + 3D-Speaker), per jendela 3 menit dengan titik simpan. */
    private fun runSpeakers(rec: Recording): Boolean {
        if (!ensureModel(rec, JobKind.SPEAKERS, MacModel.SPEAKERS)) return false
        status = JobStatus(rec.id, JobKind.SPEAKERS, tr("Memuat model pembicara…", "Loading speaker model…"), 0f)
        val ckpt = ckptFile(rec, JobKind.SPEAKERS)
        val shift = SpeakerLabeler.shiftFor(rec.wav)
        val resume = Checkpoints.decodeSpeakers(runCatching { ckpt.readBytes() }.getOrDefault(ByteArray(0)))
            ?.takeIf { it.wavLength == rec.wav.length() && it.shift == shift }
        resume?.let { Log.write("proses", "pembicara lanjut dari ${(it.fraction * 100).toInt()}%") }
        val labeler = SpeakerLabeler(MacModel.SPEAKERS.file(0), MacModel.SPEAKERS.file(1), threads = threads, windowShiftRatio = shift)
        val t0 = System.currentTimeMillis()
        val startFrac = resume?.fraction ?: 0f
        val result = try {
            labeler.run(
                rec.wav,
                resume = resume?.state,
                onWindow = { state ->
                    runCatching {
                        val tmp = File(ckpt.parentFile, ckpt.name + ".tmp")
                        tmp.writeBytes(Checkpoints.encodeSpeakers(Checkpoints.Speakers(rec.wav.length(), shift, state)))
                        tmp.renameTo(ckpt) || (ckpt.delete() && tmp.renameTo(ckpt))
                    }
                },
            ) { f ->
                val el = System.currentTimeMillis() - t0
                val eta = if (f - startFrac > 0.02f && el > 20_000) ((1 - f) * el / (f - startFrac)).toLong() else null
                status = JobStatus(rec.id, JobKind.SPEAKERS, JobKind.SPEAKERS.label, f, eta)
                !cancelled(rec)
            }
        } finally {
            labeler.release()
        }
        if (result == null) return false
        Log.write("proses", "pembicara: ${result.centroids.size} orang, ${result.spans.size} rentang, ${(System.currentTimeMillis() - t0) / 1000} dtk")
        rec.update { doc ->
            val speakers = result.centroids.indices.map { i -> Speaker(i, "Pembicara ${i + 1}", result.centroids[i]) }
            doc.copy(
                segments = doc.segments.map { it.copy(speakerId = SpeakerLabeler.speakerFor(result.spans, it.startMs, it.endMs)) },
                speakers = speakers,
            )
        }
        return true
    }
}
