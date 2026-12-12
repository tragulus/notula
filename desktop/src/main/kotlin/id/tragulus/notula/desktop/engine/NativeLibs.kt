package id.tragulus.notula.desktop.engine

import java.io.File

/**
 * Notula Mac 0.2.14: memuat pustaka native yang dibundel di Notula.app (Contents/app/resources). Dipakai juga oleh API
 * sherpa-onnx yang disalin dari :app (System.loadLibrary diganti panggilan ini saat build).
 */
object NativeLibs {
    private val loaded = HashSet<String>()

    val dir: File? get() = System.getProperty("compose.application.resources.dir")?.let(::File)?.takeIf { it.isDirectory }
        ?: System.getProperty("notula.native.dir")?.let(::File)?.takeIf { it.isDirectory }

    @Synchronized
    fun load(name: String) {
        if (name in loaded) return
        val d = dir
        val file = d?.let { File(it, "lib$name.dylib") }
        if (file != null && file.exists()) System.load(file.absolutePath) else System.loadLibrary(name)
        loaded += name
        Log.write("native", "pustaka $name dimuat dari ${file?.absolutePath ?: "java.library.path"}")
    }

    fun available(name: String): Boolean = dir?.let { File(it, "lib$name.dylib").exists() } == true
}
