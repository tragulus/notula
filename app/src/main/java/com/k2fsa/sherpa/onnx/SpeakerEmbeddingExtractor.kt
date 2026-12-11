// Notula: API Kotlin ekstraktor sidik suara sherpa-onnx (Apache-2.0), mengikuti antarmuka JNI yang dibundel.
package com.k2fsa.sherpa.onnx

data class SpeakerEmbeddingExtractorConfig(
    var model: String = "",
    var numThreads: Int = 1,
    var debug: Boolean = false,
    var provider: String = "cpu",
)

class SpeakerEmbeddingExtractor(val config: SpeakerEmbeddingExtractorConfig) {
    private var ptr: Long = newFromFile(config)

    init {
        require(ptr != 0L) { "Gagal memuat model sidik suara" }
    }

    fun createStream(): OnlineStream = OnlineStream(createStream(ptr))

    fun isReady(stream: OnlineStream): Boolean = isReady(ptr, stream.ptr)

    fun compute(stream: OnlineStream): FloatArray = compute(ptr, stream.ptr)

    fun dim(): Int = dim(ptr)

    fun release() {
        if (ptr != 0L) {
            delete(ptr)
            ptr = 0
        }
    }

    protected fun finalize() = release()

    private external fun newFromFile(config: SpeakerEmbeddingExtractorConfig): Long
    private external fun delete(ptr: Long)
    private external fun createStream(ptr: Long): Long
    private external fun isReady(ptr: Long, streamPtr: Long): Boolean
    private external fun compute(ptr: Long, streamPtr: Long): FloatArray
    private external fun dim(ptr: Long): Int

    companion object {
        init {
            System.loadLibrary("sherpa-onnx-jni")
        }
    }
}
