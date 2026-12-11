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

/**
 * Notula: label pembicara untuk satu berkas WAV 16 kHz mono. Audio diproses per jendela 10 menit agar hemat memori;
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
    fun run(wav: File, onProgress: (Float) -> Boolean): LabelResult? {
        val totalSamples = ((wav.length() - HEADER) / 2).coerceAtLeast(0L)
        if (totalSamples < SAMPLE_RATE) return LabelResult(emptyList(), emptyList())
        val spans = ArrayList<SpeakerSpan>()
        val centroids = ArrayList<FloatArray>()
        val weights = ArrayList<Int>()

        RandomAccessFile(wav, "r").use { raf ->
            var offset = 0L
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
            }
        }
        onProgress(1f)

        // Nomori ulang menurut urutan pertama kali bicara: "Pembicara 1" adalah yang pertama terdengar.
        val order = spans.sortedBy { it.startMs }.map { it.speaker }.distinct()
        val remap = order.withIndex().associate { (newIdx, old) -> old to newIdx }
        return LabelResult(
            spans = spans.mapNotNull { s -> remap[s.speaker]?.let { s.copy(speaker = it) } }.sortedBy { it.startMs },
            centroids = order.map { centroids[it] },
        )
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
        private const val WINDOW_SAMPLES = 10L * 60 * SAMPLE_RATE
        /** Geser jendela segmentasi (×10 dtk). Notula 0.2.5: 0.25 (2,5 dtk), ±4× lebih sedikit potongan dari 0.1. */
        const val WINDOW_SHIFT_RATIO = 0.25f
        private const val LONG_SHIFT_RATIO = 0.5f
        private const val LONG_AUDIO_SAMPLES = 20L * 60 * SAMPLE_RATE

        /** Notula 0.2.9: geser jendela segmentasi menurut panjang rekaman (lihat SpeakerService). */
        fun shiftFor(wav: File): Float =
            if ((wav.length() - HEADER) / 2 > LONG_AUDIO_SAMPLES) LONG_SHIFT_RATIO else WINDOW_SHIFT_RATIO
        private const val MIN_SEGMENTATION_BYTES = 5_000_000L
        private const val MIN_EMBEDDING_BYTES = 30_000_000L
        private const val MAX_EMBED_SAMPLES = 20 * SAMPLE_RATE
        /** Ambang pengelompokan di dalam satu jendela (bawaan sherpa-onnx). */
        private const val CLUSTER_THRESHOLD = 0.5f
        /** Kemiripan minimal untuk menyatukan pembicara antar jendela. */
        private const val MERGE_THRESHOLD = 0.45f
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
