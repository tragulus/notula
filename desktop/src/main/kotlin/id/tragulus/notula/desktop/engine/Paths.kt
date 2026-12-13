package id.tragulus.notula.desktop.engine

import java.io.File

/** Folder data Notula: Mac ~/Library/Application Support/Notula, Windows %LOCALAPPDATA%\\Notula (0.2.19). */
object Paths {
    val root = Platform.dataRoot.apply { mkdirs() }
    val library = File(root, "library").apply { mkdirs() }
    val models = File(root, "models").apply { mkdirs() }
    val version: String = System.getProperty("notula.version") ?: "dev"

    fun sizeOf(f: File): Long = if (f.isDirectory) f.listFiles().orEmpty().sumOf(::sizeOf) else f.length()
}
