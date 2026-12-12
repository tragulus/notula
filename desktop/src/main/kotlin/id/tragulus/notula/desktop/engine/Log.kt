package id.tragulus.notula.desktop.engine

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Notula Mac 0.2.14: log proses di ~/Library/Logs/Notula/proses.log (tanpa isi transkrip). */
object Log {
    val dir = File(System.getProperty("user.home"), "Library/Logs/Notula")
    val file get() = File(dir, "proses.log")
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)

    @Synchronized
    fun write(tag: String, msg: String) {
        runCatching {
            dir.mkdirs()
            if (file.length() > 1_000_000) file.renameTo(File(dir, "proses.1.log"))
            file.appendText("${fmt.format(Date())} [$tag] $msg\n")
        }
        System.err.println("[$tag] $msg")
    }
}
