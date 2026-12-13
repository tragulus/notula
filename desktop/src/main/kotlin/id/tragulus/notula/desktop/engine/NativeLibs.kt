package id.tragulus.notula.desktop.engine

import java.io.File

/**
 * Notula Mac 0.2.14: memuat pustaka native yang dibundel di app (Contents/app/resources di Mac, app\resources di
 * Windows). Dipakai juga oleh API sherpa-onnx yang disalin dari :app (System.loadLibrary diganti panggilan ini saat
 * build).
 *
 * Notula 0.2.19 (Windows): Windows tidak mencari pustaka pendamping di folder pustaka yang dimuat, dan Windows sendiri
 * punya onnxruntime.dll lama di System32. Jadi pustaka pendamping dimuat lebih dulu dari folder app, dengan path penuh.
 */
object NativeLibs {
    private val loaded = HashSet<String>()

    /** Pustaka pendamping yang harus dimuat lebih dulu di Windows. */
    private val windowsDeps = mapOf(
        "sherpa-onnx-jni" to listOf("onnxruntime_providers_shared", "onnxruntime"),
    )

    val dir: File? get() = System.getProperty("compose.application.resources.dir")?.let(::File)?.takeIf { it.isDirectory }
        ?: System.getProperty("notula.native.dir")?.let(::File)?.takeIf { it.isDirectory }

    @Synchronized
    fun load(name: String) {
        if (name in loaded) return
        val d = dir
        if (Platform.isWindows && d != null) {
            for (dep in windowsDeps[name].orEmpty()) {
                val f = File(d, Platform.libName(dep))
                if (f.exists() && dep !in loaded) runCatching { System.load(f.absolutePath); loaded += dep }
                    .onFailure { Log.write("native", "pendamping $dep gagal dimuat: ${it.message}") }
            }
        }
        val file = d?.let { File(it, Platform.libName(name)) }
        if (file != null && file.exists()) System.load(file.absolutePath) else System.loadLibrary(name)
        loaded += name
        Log.write("native", "pustaka $name dimuat dari ${file?.absolutePath ?: "java.library.path"}")
    }

    fun available(name: String): Boolean = dir?.let { File(it, Platform.libName(name)).exists() } == true
}
