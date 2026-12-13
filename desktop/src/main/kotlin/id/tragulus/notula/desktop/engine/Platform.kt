package id.tragulus.notula.desktop.engine

import java.io.File

/**
 * Notula 0.2.19: satu kode untuk Mac dan Windows. Semua yang berbeda antarsistem (folder data, nama pustaka native,
 * pembantu, membuka berkas, setelan kurangi gerakan) dikumpulkan di sini, jadi tampilan dan proses tetap sama.
 */
object Platform {
    private val os = System.getProperty("os.name").orEmpty().lowercase()
    val isWindows = os.startsWith("windows")
    val isMac = os.contains("mac") || os.contains("darwin")

    /** Notula 0.2.20: pemuat Vulkan dari driver kartu grafis terpasang di Windows. */
    val vulkanLoader: Boolean by lazy {
        isWindows && File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\vulkan-1.dll").isFile
    }

    /** Nama perangkat untuk teks antarmuka: "Mac" atau "PC". */
    val device: String get() = if (isWindows) "PC" else "Mac"

    /** Nama sistem untuk layar Tentang dan log. */
    val label: String get() = if (isWindows) "Windows" else "Mac"

    /** Folder data: Mac ~/Library/Application Support/Notula, Windows %LOCALAPPDATA%\Notula. */
    val dataRoot: File
        get() = if (isWindows) {
            val base = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                ?: File(System.getProperty("user.home"), "AppData/Local").path
            File(base, "Notula")
        } else File(System.getProperty("user.home"), "Library/Application Support/Notula")

    /** Folder log: Mac ~/Library/Logs/Notula, Windows %LOCALAPPDATA%\Notula\Logs. */
    val logDir: File
        get() = if (isWindows) File(dataRoot, "Logs") else File(System.getProperty("user.home"), "Library/Logs/Notula")

    /** Nama berkas pustaka native: libX.dylib (Mac) atau X.dll (Windows). */
    fun libName(name: String) = if (isWindows) "$name.dll" else "lib$name.dylib"

    /** Nama berkas program pembantu: X (Mac) atau X.exe (Windows). */
    fun exeName(name: String) = if (isWindows) "$name.exe" else name

    /** Tampilkan berkas di Finder / File Explorer. */
    fun reveal(f: File) {
        runCatching {
            if (isWindows) ProcessBuilder("explorer.exe", "/select,${f.absolutePath}").start()
            else ProcessBuilder("/usr/bin/open", "-R", f.absolutePath).start()
        }
    }

    /** Buka berkas dengan aplikasi bawaannya (DMG di Mac, penginstal .exe di Windows). */
    fun open(f: File) {
        if (isWindows) {
            runCatching { java.awt.Desktop.getDesktop().open(f) }.getOrElse {
                ProcessBuilder("cmd.exe", "/c", "start", "", f.absolutePath).start()
            }
        } else ProcessBuilder("/usr/bin/open", f.absolutePath).start()
    }

    /** Setelan sistem untuk mengurangi gerakan/animasi, dibaca sekali. */
    val reduceMotion: Boolean by lazy {
        runCatching {
            if (isWindows) {
                // Pengaturan > Aksesibilitas > Efek visual > Efek animasi: mati = MinAnimate 0.
                val out = run("reg", "query", "HKCU\\Control Panel\\Desktop\\WindowMetrics", "/v", "MinAnimate")
                Regex("MinAnimate\\s+REG_SZ\\s+(\\d)").find(out)?.groupValues?.get(1) == "0"
            } else run("defaults", "read", "com.apple.universalaccess", "reduceMotion").trim() == "1"
        }.getOrDefault(false)
    }

    /** Jumlah inti untuk Whisper: P-core di Apple Silicon, setengah prosesor logis di Windows. */
    val threads: Int by lazy {
        val mac = if (isMac) runCatching { run("/usr/sbin/sysctl", "-n", "hw.perflevel0.physicalcpu").trim().toInt() }.getOrNull() else null
        (mac ?: (Runtime.getRuntime().availableProcessors() / 2)).coerceIn(2, if (isWindows) 12 else 8)
    }

    private fun run(vararg cmd: String): String {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        return out
    }
}
