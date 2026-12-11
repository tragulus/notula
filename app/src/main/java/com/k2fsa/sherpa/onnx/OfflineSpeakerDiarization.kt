// Notula: API Kotlin untuk diarisasi pembicara sherpa-onnx (Apache-2.0), disusun mengikuti antarmuka JNI
// libsherpa-onnx-jni.so yang sudah dibundel. Nama kelas dan field harus sama persis dengan yang dibaca kode native.
package com.k2fsa.sherpa.onnx

data class OfflineSpeakerSegmentationPyannoteModelConfig(
    var model: String = "",
)

data class OfflineSpeakerSegmentationModelConfig(
    var pyannote: OfflineSpeakerSegmentationPyannoteModelConfig = OfflineSpeakerSegmentationPyannoteModelConfig(),
    var numThreads: Int = 1,
    var debug: Boolean = false,
    var provider: String = "cpu",
)

data class FastClusteringConfig(
    var numClusters: Int = -1,
    var threshold: Float = 0.5f,
)

data class OfflineSpeakerDiarizationConfig(
    var segmentation: OfflineSpeakerSegmentationModelConfig = OfflineSpeakerSegmentationModelConfig(),
    var embedding: SpeakerEmbeddingExtractorConfig = SpeakerEmbeddingExtractorConfig(),
    var clustering: FastClusteringConfig = FastClusteringConfig(),
    var minDurationOn: Float = 0.2f,
    var minDurationOff: Float = 0.5f,
)

class OfflineSpeakerDiarizationSegment(
    val start: Float,
    val end: Float,
    val speaker: Int,
) {
    /** Beberapa versi native memakai konstruktor dengan satu nilai tambahan. */
    constructor(start: Float, end: Float, speaker: Int, @Suppress("UNUSED_PARAMETER") extra: Float) :
        this(start, end, speaker)
}

class OfflineSpeakerDiarization(val config: OfflineSpeakerDiarizationConfig) {
    private var ptr: Long = newFromFile(config)

    init {
        require(ptr != 0L) { "Gagal memuat model diarisasi" }
    }

    fun sampleRate(): Int = getSampleRate(ptr)

    fun process(samples: FloatArray): Array<OfflineSpeakerDiarizationSegment> = process(ptr, samples)

    fun release() {
        if (ptr != 0L) {
            delete(ptr)
            ptr = 0
        }
    }

    protected fun finalize() = release()

    private external fun delete(ptr: Long)
    private external fun newFromFile(config: OfflineSpeakerDiarizationConfig): Long
    private external fun getSampleRate(ptr: Long): Int
    private external fun process(ptr: Long, samples: FloatArray): Array<OfflineSpeakerDiarizationSegment>

    companion object {
        init {
            System.loadLibrary("sherpa-onnx-jni")
        }
    }
}
