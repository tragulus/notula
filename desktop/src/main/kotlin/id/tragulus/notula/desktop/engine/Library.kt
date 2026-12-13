package id.tragulus.notula.desktop.engine

import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.NotulaFile
import id.tragulus.notula.core.RecordingMeta
import java.io.File
import java.util.UUID

/**
 * Notula Mac 0.2.14: satu rekaman di pustaka. Disimpan di ~/Library/Application Support/Notula/library/<id>/:
 * doc.notula (transkrip, pembicara, catatan; tanpa audio), audio.wav (16 kHz mono), dan berkas titik simpan proses.
 */
class Recording(val id: String, val dir: File, doc: NotulaDocument) {
    @Volatile var doc: NotulaDocument = doc
        private set
    val wav: File get() = File(dir, "audio.wav")
    val docFile: File get() = File(dir, "doc.notula")
    fun checkpoint(kind: String): File = File(dir, "$kind.ckpt")

    @Synchronized
    fun update(change: (NotulaDocument) -> NotulaDocument) {
        doc = change(doc)
        save()
    }

    @Synchronized
    fun save() {
        val tmp = File(dir, "doc.notula.tmp")
        tmp.outputStream().use { NotulaFile.write(doc, null, it) }
        if (!tmp.renameTo(docFile)) { docFile.delete(); tmp.renameTo(docFile) }
    }

    /** Ekspor .notula lengkap dengan audio, bisa dibuka di HP. */
    fun export(out: File) {
        val d = doc.copy(meta = doc.meta.copy(audioEntry = "audio.wav", sourceDevice = doc.meta.sourceDevice.ifBlank { Platform.device }))
        out.outputStream().use { NotulaFile.write(d, wav, it) }
    }
}

object Library {
    val audioExt = setOf("wav", "m4a", "mp3", "aac", "caf", "aiff", "aif", "mp4", "mov")

    fun loadAll(): List<Recording> = Paths.library.listFiles().orEmpty()
        .filter { it.isDirectory }
        .mapNotNull { dir ->
            val f = File(dir, "doc.notula")
            runCatching { Recording(dir.name, dir, f.inputStream().use { NotulaFile.read(it) }) }
                .onFailure { Log.write("pustaka", "gagal membaca ${dir.name}: ${it.message}") }
                .getOrNull()
        }
        .sortedByDescending { it.doc.meta.createdAtEpochMs }

    /** Impor audio atau .notula; audio diubah ke WAV 16 kHz mono agar bisa diputar dan diproses. */
    fun import(src: File): Recording {
        val id = UUID.randomUUID().toString().substring(0, 8) + "-" + System.currentTimeMillis()
        val dir = File(Paths.library, id).apply { mkdirs() }
        try {
            val doc: NotulaDocument
            if (src.extension.equals(NotulaFile.EXTENSION, ignoreCase = true)) {
                val read = src.inputStream().use { NotulaFile.read(it) }
                val raw = File(dir, "import-audio.tmp")
                val has = src.inputStream().use { NotulaFile.extractAudio(it, read.meta.audioEntry, raw) }
                if (has) {
                    Audio.convertTo16k(raw, File(dir, "audio.wav"))
                    raw.delete()
                }
                doc = read.copy(meta = read.meta.copy(audioEntry = "audio.wav"))
            } else {
                val t0 = System.currentTimeMillis()
                Audio.convertTo16k(src, File(dir, "audio.wav"))
                Log.write("impor", "${src.extension} → WAV 16 kHz dalam ${System.currentTimeMillis() - t0} ms")
                doc = NotulaDocument(
                    meta = RecordingMeta(
                        title = src.nameWithoutExtension,
                        createdAtEpochMs = src.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis(),
                        durationMs = Audio.durationMs(File(dir, "audio.wav")),
                        sourceDevice = Platform.device,
                        audioEntry = "audio.wav",
                    ),
                )
            }
            val wav = File(dir, "audio.wav")
            val fixed = if (wav.exists() && doc.meta.durationMs <= 0) doc.copy(meta = doc.meta.copy(durationMs = Audio.durationMs(wav))) else doc
            return Recording(id, dir, fixed).also { it.save() }
        } catch (e: Throwable) {
            dir.deleteRecursively()
            throw e
        }
    }

    fun delete(rec: Recording) {
        rec.dir.deleteRecursively()
    }
}
