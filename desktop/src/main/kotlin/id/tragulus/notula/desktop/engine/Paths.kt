package id.tragulus.notula.desktop.engine

import java.io.File

/** Folder data Notula Mac: ~/Library/Application Support/Notula. */
object Paths {
    val root = File(System.getProperty("user.home"), "Library/Application Support/Notula").apply { mkdirs() }
    val library = File(root, "library").apply { mkdirs() }
    val models = File(root, "models").apply { mkdirs() }
    val version: String = System.getProperty("notula.version") ?: "dev"

    fun sizeOf(f: File): Long = if (f.isDirectory) f.listFiles().orEmpty().sumOf(::sizeOf) else f.length()
}
