package com.nousfercorp.triferNoter.speakers

import com.k2fsa.sherpa.onnx.FastClusteringConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarization
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarizationConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationPyannoteModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Rentang bicara satu pembicara (indeks global dalam satu rekaman). */
data class SpeakerSpan(val startMs: Long, val endMs: Long, val speaker: Int)

data class LabelResult(val spans: List<SpeakerSpan>, val centroids: List<FloatArray>)

/** Notula 0.2.11: keadaan setelah satu jendela selesai, untuk melanjutkan proses yang terputus. */
class LabelerState(
    val offset: Long,
    val spans: List<SpeakerSpan>,
    val centroids: List<FloatArray>,
    val weights: List<Int>,
)

/**
 * Notula: label pembicara untuk satu berkas WAV 16 kHz mono. Audio diproses per jendela 3 menit (0.2.13; sebelumnya 10) agar hemat memori dan titik simpannya rapat;
 * pembicara antar jendela disatukan lewat kemiripan sidik suara.
 */
class SpeakerLabeler(
    segmentationModel: File,
    embeddingModel: File,
    threads: Int = 2,
    windowShiftRatio: Float = WINDOW_SHIFT_RATIO,
) {
    init {
        // Notula 0.2.4: berkas model rusak/terpotong membuat native menghentikan seluruh aplikasi, jadi diperiksa dulu.
        require(segmentationModel.length() >= MIN_SEGMENTATION_BYTES && embeddingModel.length() >= MIN_EMBEDDING_BYTES) {
            "Berkas model pembicara tidak utuh. Hapus model pembicara di Pengaturan, lalu unduh ulang."
        }
    }

    private val embConfig = SpeakerEmbeddingExtractorConfig(model = embeddingModel.path, numThreads = threads)
    private val diarizer = OfflineSpeakerDiarization(
        OfflineSpeakerDiarizationConfig(
            segmentation = OfflineSpeakerSegmentationModelConfig(
                pyannote = OfflineSpeakerSegmentationPyannoteModelConfig(segmentationModel.path, windowShiftRatio),
                numThreads = threads,
            ),
            embedding = embConfig,
            clustering = FastClusteringConfig(numClusters = -1, threshold = CLUSTER_THRESHOLD),
            minDurationOn = 0.3f,
            minDurationOff = 0.5f,
        ),
    )
    private val extractor = SpeakerEmbeddingExtractor(embConfig)
    private var withCallback = true

    fun release() {
        diarizer.release()
        extractor.release()
    }

    /** [onProgress] menerima 0..1; kembalikan false untuk membatalkan. */
    fun run(
        wav: File,
        resume: LabelerState? = null,
        onWindow: ((LabelerState) -> Unit)? = null,
        onProgress: (Float) -> Boolean,
    ): LabelResult? {
        val totalSamples = ((wav.length() - HEADER) / 2).coerceAtLeast(0L)
        val last = process(wav, totalSamples, resume, onWindow, onProgress) ?: return null
        return finish(last)
    }

    /** Satu jendela penuh berikutnya; lihat [windowReady]. */
    fun advance(wav: File, state: LabelerState?): LabelerState =
        process(wav, (state?.offset ?: 0L) + WINDOW_SAMPLES, state, null) { true }!!

    private fun process(
        wav: File, totalSamples: Long, resume: LabelerState?, onWindow: ((LabelerState) -> Unit)?, onProgress: (Float) -> Boolean,
    ): LabelerState? {
        if (totalSamples < SAMPLE_RATE) return LabelerState(0L, emptyList(), emptyList(), emptyList())
        val spans = ArrayList<SpeakerSpan>(resume?.spans.orEmpty())
        val centroids = ArrayList<FloatArray>(resume?.centroids.orEmpty())
        val weights = ArrayList<Int>(resume?.weights.orEmpty())

        var offset = resume?.offset?.coerceIn(0L, totalSamples) ?: 0L
        RandomAccessFile(wav, "r").use { raf ->
            while (offset < totalSamples) {
                if (!onProgress(offset.toFloat() / totalSamples)) return null
                val n = minOf(WINDOW_SAMPLES, totalSamples - offset).toInt()
                if (n < SAMPLE_RATE) break
                val samples = read(raf, offset, n)
                // Notula 0.2.4: kemajuan dilaporkan per potongan di dalam jendela, bukan hanya antarjendela.
                val start = offset
                var stop = false
                val local = if (withCallback) {
                    try {
                        diarizer.processWithCallback(samples) { done, total ->
                            if (total > 0 && !stop) {
                                val within = done.toFloat() / total * 0.9f
                                if (!onProgress((start + within * n) / totalSamples)) stop = true
                            }
                        }
                    } catch (e: LinkageError) {
                        // Cadangan bila pustaka native tidak menyediakan laporan kemajuan.
                        withCallback = false
                        diarizer.process(samples)
                    }
                } else {
                    diarizer.process(samples)
                }
                if (stop || !onProgress((start + 0.9f * n) / totalSamples)) return null
                val baseMs = offset * 1000L / SAMPLE_RATE

                // Satu sidik suara per pembicara lokal dari potongan-potongan bicaranya (maks. ±20 dtk).
                val mapping = HashMap<Int, Int>()
                for (sp in local.map { it.speaker }.distinct()) {
                    val parts = local.filter { it.speaker == sp && it.end - it.start >= 0.4f }
                    val emb = embed(samples, parts.map { it.start to it.end }) ?: continue
                    var best = -1
                    var bestScore = MERGE_THRESHOLD
                    for ((i, c) in centroids.withIndex()) {
                        val score = Embeddings.cosine(c, emb)
                        if (score > bestScore) {
                            bestScore = score
                            best = i
                        }
                    }
                    if (best < 0) {
                        centroids += Embeddings.normalize(emb)
                        weights += 1
                        best = centroids.size - 1
                    } else {
                        centroids[best] = Embeddings.merge(centroids[best], weights[best], emb)
                        weights[best] = weights[best] + 1
                    }
                    mapping[sp] = best
                }
                for (seg in local) {
                    val g = mapping[seg.speaker] ?: continue
                    spans += SpeakerSpan(baseMs + (seg.start * 1000).toLong(), baseMs + (seg.end * 1000).toLong(), g)
                }
                offset += n
                onWindow?.invoke(LabelerState(offset, spans.toList(), centroids.map { it.copyOf() }, weights.toList()))
            }
        }
        onProgress(1f)
        return LabelerState(offset, spans, centroids, weights)
    }

    private fun finish(state: LabelerState): LabelResult {
        val spans = ArrayList(state.spans)
        val centroids = ArrayList(state.centroids)
        // Notula 0.2.10: rapikan pembicara global agar satu orang tidak terpecah jadi banyak label.
        val target = consolidate(spans, centroids)
        for (i in spans.indices) spans[i] = spans[i].copy(speaker = target[spans[i].speaker])

        // Nomori ulang menurut urutan pertama kali bicara: "Pembicara 1" adalah yang pertama terdengar.
        val order = spans.sortedBy { it.startMs }.map { it.speaker }.distinct()
        val remap = order.withIndex().associate { (newIdx, old) -> old to newIdx }
        return LabelResult(
            spans = spans.mapNotNull { s -> remap[s.speaker]?.let { s.copy(speaker = it) } }.sortedBy { it.startMs },
            centroids = order.map { centroids[it] },
        )
    }

    /**
     * Notula 0.2.10: (1) gabungkan pembicara global yang sidik suaranya mirip (setelah semua jendela selesai, rata-rata
     * berbobot lama bicara), lalu (2) pembicara dengan total bicara sangat sedikit digabung ke pembicara utama yang paling
     * mirip. Kembalikan peta indeks lama -> indeks wakil; [centroids] diperbarui di tempat.
     */
    private fun consolidate(spans: List<SpeakerSpan>, centroids: MutableList<FloatArray>): IntArray {
        val n = centroids.size
        val target = IntArray(n) { it }
        if (n <= 1) return target
        val dur = LongArray(n)
        for (s in spans) dur[s.speaker] += (s.endMs - s.startMs).coerceAtLeast(0L)
        val alive = BooleanArray(n) { dur[it] > 0 }
        val sim = Array(n) { i -> FloatArray(n) { j -> if (i == j) -1f else Embeddings.cosine(centroids[i], centroids[j]) } }

        fun absorb(keep: Int, drop: Int) {
            val wk = dur[keep].coerceAtLeast(1L).toFloat()
            val wd = dur[drop].coerceAtLeast(1L).toFloat()
            val a = Embeddings.normalize(centroids[keep])
            val b = Embeddings.normalize(centroids[drop])
            centroids[keep] = Embeddings.normalize(FloatArray(a.size) { (a[it] * wk + b[it] * wd) / (wk + wd) })
            dur[keep] += dur[drop]
            alive[drop] = false
            for (k in 0 until n) if (target[k] == drop) target[k] = keep
            for (k in 0 until n) {
                if (k == keep || !alive[k]) continue
                val c = Embeddings.cosine(centroids[keep], centroids[k])
                sim[keep][k] = c
                sim[k][keep] = c
            }
        }

        // (1) Penggabungan aglomeratif: pasangan paling mirip dulu, selama di atas ambang.
        while (true) {
            var bi = -1
            var bj = -1
            var best = REMERGE_THRESHOLD
            for (i in 0 until n) {
                if (!alive[i]) continue
                for (j in i + 1 until n) {
                    if (alive[j] && sim[i][j] > best) {
                        best = sim[i][j]
                        bi = i
                        bj = j
                    }
                }
            }
            if (bi < 0) break
            if (dur[bi] >= dur[bj]) absorb(bi, bj) else absorb(bj, bi)
        }

        // (2) Pembicara "remah" (total bicara < MIN_SPEAKER_MS) masuk ke pembicara utama yang paling mirip.
        val major = (0 until n).filter { alive[it] && dur[it] >= MIN_SPEAKER_MS }
        if (major.isNotEmpty()) {
            for (i in (0 until n).filter { alive[it] && dur[it] < MIN_SPEAKER_MS }.sortedBy { dur[it] }) {
                val to = major.maxByOrNull { sim[i][it] } ?: continue
                absorb(to, i)
            }
        }
        return target
    }

    private fun embed(samples: FloatArray, ranges: List<Pair<Float, Float>>): FloatArray? {
        if (ranges.isEmpty()) return null
        val picked = ArrayList<FloatArray>()
        var total = 0
        for ((s, e) in ranges.sortedByDescending { it.second - it.first }) {
            val a = (s * SAMPLE_RATE).toInt().coerceIn(0, samples.size)
            val b = (e * SAMPLE_RATE).toInt().coerceIn(a, samples.size)
            if (b - a <= 0) continue
            picked += samples.copyOfRange(a, b)
            total += b - a
            if (total >= MAX_EMBED_SAMPLES) break
        }
        if (total < SAMPLE_RATE / 2) return null
        val stream = extractor.createStream()
        return try {
            for (p in picked) stream.acceptWaveform(p, SAMPLE_RATE)
            stream.inputFinished()
            if (!extractor.isReady(stream)) null else extractor.compute(stream)
        } finally {
            stream.release()
        }
    }

    private fun read(raf: RandomAccessFile, startSample: Long, n: Int): FloatArray {
        val bytes = ByteArray(n * 2)
        raf.seek(HEADER + startSample * 2)
        raf.readFully(bytes)
        val sb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(n) { sb.get() / 32768f }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val HEADER = 44L
        /** Notula 0.2.13: 10 → 3 menit, agar titik simpan lebih rapat (paling banyak ±3 menit audio diulang). */
        private const val WINDOW_SAMPLES = 3L * 60 * SAMPLE_RATE
        /** Geser jendela segmentasi (×10 dtk). Notula 0.2.5: 0.25 (2,5 dtk), ±4× lebih sedikit potongan dari 0.1. */
        const val WINDOW_SHIFT_RATIO = 0.25f
        private const val LONG_SHIFT_RATIO = 0.5f
        private const val LONG_AUDIO_SAMPLES = 20L * 60 * SAMPLE_RATE

        /** Notula 0.2.9: geser jendela segmentasi menurut panjang rekaman (lihat SpeakerService). */
        fun shiftFor(wav: File): Float = shiftFor((wav.length() - HEADER) / 2)

        fun shiftFor(samples: Long): Float = if (samples > LONG_AUDIO_SAMPLES) LONG_SHIFT_RATIO else WINDOW_SHIFT_RATIO

        /** Satu jendela penuh sesudah [state] sudah tertulis di [wav] (dipakai saat WAV masih bertambah). */
        fun windowReady(wav: File, state: LabelerState?): Boolean =
            (wav.length() - HEADER) / 2 - (state?.offset ?: 0L) >= WINDOW_SAMPLES
        private const val MIN_SEGMENTATION_BYTES = 5_000_000L
        private const val MIN_EMBEDDING_BYTES = 30_000_000L
        private const val MAX_EMBED_SAMPLES = 20 * SAMPLE_RATE
        /**
         * Ambang pengelompokan di dalam satu jendela. Makin besar makin sedikit pembicara. Notula 0.2.10: 0.5 (bawaan
         * sherpa-onnx) memecah satu orang menjadi banyak label pada rapat panjang, dinaikkan ke 0.8.
         */
        private const val CLUSTER_THRESHOLD = 0.8f
        /** Kemiripan minimal untuk menyatukan pembicara antar jendela. */
        private const val MERGE_THRESHOLD = 0.45f
        /** Notula 0.2.10: kemiripan minimal untuk menyatukan pembicara global setelah semua jendela selesai. */
        private const val REMERGE_THRESHOLD = 0.45f
        /** Notula 0.2.10: pembicara dengan total bicara di bawah ini digabung ke pembicara utama terdekat. */
        private const val MIN_SPEAKER_MS = 20_000L
        /** Kemiripan minimal untuk menamai pembicara dari profil suara. */
        const val PROFILE_THRESHOLD = 0.6f

        /** Pembicara untuk rentang [startMs, endMs): yang paling banyak tumpang tindih, atau yang terdekat (≤1 dtk). */
        fun speakerFor(spans: List<SpeakerSpan>, startMs: Long, endMs: Long): Int? {
            val overlap = HashMap<Int, Long>()
            for (s in spans) {
                val o = minOf(endMs, s.endMs) - maxOf(startMs, s.startMs)
                if (o > 0) overlap[s.speaker] = (overlap[s.speaker] ?: 0L) + o
            }
            overlap.maxByOrNull { it.value }?.let { return it.key }
            val mid = (startMs + endMs) / 2
            return spans.minByOrNull { minOf(kotlin.math.abs(it.startMs - mid), kotlin.math.abs(it.endMs - mid)) }
                ?.takeIf { minOf(kotlin.math.abs(it.startMs - mid), kotlin.math.abs(it.endMs - mid)) <= 1_000 }
                ?.speaker
        }
    }
}
