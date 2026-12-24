package id.tragulus.notula.desktop.engine

import java.io.File

/**
 * Notula 0.2.19: satu kode untuk Mac dan Windows; 0.3.0: juga Linux. Semua yang berbeda antarsistem (folder data, nama
 * pustaka native, pembantu, membuka berkas, setelan kurangi gerakan) dikumpulkan di sini, jadi tampilan dan proses tetap
 * sama.
 */
object Platform {
    private val os = System.getProperty("os.name").orEmpty().lowercase()
    val isWindows = os.startsWith("windows")
    val isMac = os.contains("mac") || os.contains("darwin")
    val isLinux = !isWindows && !isMac

    /** Windows atau Linux: Whisper di GPU lewat Vulkan atau di CPU, tanpa Apple Intelligence. */
    val isPc = !isMac

    /** Notula 0.2.20: pemuat Vulkan dari driver kartu grafis (Windows vulkan-1.dll, Linux libvulkan.so.1). */
    val vulkanLoader: Boolean by lazy {
        when {
            isWindows -> File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\vulkan-1.dll").isFile
            isLinux -> listOf(
                "/usr/lib/x86_64-linux-gnu/libvulkan.so.1", "/usr/lib64/libvulkan.so.1", "/usr/lib/libvulkan.so.1",
                "/lib/x86_64-linux-gnu/libvulkan.so.1",
            ).any { File(it).isFile }
            else -> false
        }
    }

    /** Nama perangkat untuk teks antarmuka: "Mac" atau "PC". */
    val device: String get() = if (isPc) "PC" else "Mac"

    /** Nama sistem untuk layar Tentang dan log. */
    val label: String get() = when { isWindows -> "Windows"; isLinux -> "Linux"; else -> "Mac" }

    private val localAppData: String
        get() = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
            ?: File(System.getProperty("user.home"), "AppData/Local").path

    /**
     * Folder data: Mac ~/Library/Application Support/Notula, Windows %LOCALAPPDATA%\KeraniData, Linux ~/.local/share/Notula.
     * Di Mac dan Linux nama lama dipertahankan saat Notula menjadi Kerani, supaya rekaman yang ada langsung terbaca.
     */
    val dataRoot: File by lazy {
        when {
            isWindows -> {
                val old = File(localAppData, "Notula")
                // Notula lama yang masih terbuka memakai data itu; jangan dipindah selagi dipakai.
                if (oldAppRunning(File(old, "Notula.exe"))) old else DataFolder.resolve(old, File(localAppData, "KeraniData"))
            }
            isLinux -> File(
                System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: File(System.getProperty("user.home"), ".local/share").path,
                "Notula",
            )
            else -> File(System.getProperty("user.home"), "Library/Application Support/Notula")
        }
    }

    private fun oldAppRunning(exe: File): Boolean = runCatching {
        ProcessHandle.allProcesses().anyMatch { it.info().command().orElse("").equals(exe.path, ignoreCase = true) }
    }.getOrDefault(false)

    /**
     * Kerani 0.3.7: Notula lama yang masih terpasang di samping Kerani dan sudah aman dihapus, atau null. Di Windows
     * hanya bila datanya sudah dipindah, karena mencopot Notula menghapus folder %LOCALAPPDATA%\Notula.
     */
    val oldApp: File?
        get() = when {
            isWindows -> File(localAppData, "Notula/Notula.exe").takeIf { it.isFile && dataRoot.name != "Notula" }
            isMac -> listOf(File("/Applications/Notula.app"), File(System.getProperty("user.home"), "Applications/Notula.app"))
                .firstOrNull { it.isDirectory }
            else -> null
        }

    /** Folder log: Mac ~/Library/Logs/Notula, Windows dan Linux <folder data>/Logs. */
    val logDir: File
        get() = if (isPc) File(dataRoot, "Logs") else File(System.getProperty("user.home"), "Library/Logs/Notula")

    /** Nama berkas pustaka native: libX.dylib (Mac), X.dll (Windows), libX.so (Linux). */
    fun libName(name: String) = when { isWindows -> "$name.dll"; isLinux -> "lib$name.so"; else -> "lib$name.dylib" }

    /** Nama berkas program pembantu: X (Mac, Linux) atau X.exe (Windows). */
    fun exeName(name: String) = if (isWindows) "$name.exe" else name

    /** Tampilkan berkas di Finder / File Explorer / pengelola berkas. */
    fun reveal(f: File) {
        runCatching {
            when {
                isWindows -> ProcessBuilder("explorer.exe", "/select,${f.absolutePath}").start()
                isLinux -> ProcessBuilder("xdg-open", (if (f.isDirectory) f else f.parentFile ?: f).absolutePath).start()
                else -> ProcessBuilder("/usr/bin/open", "-R", f.absolutePath).start()
            }
        }
    }

    /** Buka berkas dengan aplikasi bawaannya (DMG di Mac, penginstal .exe di Windows, .deb di Linux). */
    fun open(f: File) {
        when {
            isWindows -> runCatching { java.awt.Desktop.getDesktop().open(f) }.getOrElse {
                ProcessBuilder("cmd.exe", "/c", "start", "", f.absolutePath).start()
            }
            isLinux -> runCatching { ProcessBuilder("xdg-open", f.absolutePath).start() }.getOrElse {
                java.awt.Desktop.getDesktop().open(f)
            }
            else -> ProcessBuilder("/usr/bin/open", f.absolutePath).start()
        }
    }

    /** Setelan sistem untuk mengurangi gerakan/animasi, dibaca sekali. */
    val reduceMotion: Boolean by lazy {
        runCatching {
            when {
                // Pengaturan > Aksesibilitas > Efek visual > Efek animasi: mati = MinAnimate 0.
                isWindows -> {
                    val out = run("reg", "query", "HKCU\\Control Panel\\Desktop\\WindowMetrics", "/v", "MinAnimate")
                    Regex("MinAnimate\\s+REG_SZ\\s+(\\d)").find(out)?.groupValues?.get(1) == "0"
                }
                // GNOME: Aksesibilitas > Animasi mati.
                isLinux -> run("gsettings", "get", "org.gnome.desktop.interface", "enable-animations").trim() == "false"
                else -> run("defaults", "read", "com.apple.universalaccess", "reduceMotion").trim() == "1"
            }
        }.getOrDefault(false)
    }

    /** Jumlah inti untuk Whisper: P-core di Apple Silicon, setengah prosesor logis di Windows dan Linux. */
    val threads: Int by lazy {
        val mac = if (isMac) runCatching { run("/usr/sbin/sysctl", "-n", "hw.perflevel0.physicalcpu").trim().toInt() }.getOrNull() else null
        (mac ?: (Runtime.getRuntime().availableProcessors() / 2)).coerceIn(2, if (isPc) 12 else 8)
    }

    private fun run(vararg cmd: String): String {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        return out
    }
}
