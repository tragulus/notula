package id.tragulus.notula.desktop.engine

import id.tragulus.notula.core.EditedSegments
import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.sync.GlossaryTerm
import id.tragulus.notula.core.sync.PairingInfo
import id.tragulus.notula.core.sync.SyncBook
import id.tragulus.notula.core.sync.SyncLogic
import id.tragulus.notula.core.sync.SyncServer
import id.tragulus.notula.core.sync.SyncStore
import id.tragulus.notula.desktop.tr
import java.io.File
import java.net.InetAddress

/**
 * Notula 0.3.0: sinkron dengan HP lewat Wi-Fi lokal. Komputer menunggu HP yang sudah dipasangkan (kode QR di
 * Pengaturan). Server hanya menyala bila ada HP terpasang atau kode QR sedang ditampilkan, agar komputer yang tidak
 * memakai sinkron tidak membuka port.
 */
object DeskSync {
    val book: SyncBook by lazy { SyncBook(File(Paths.root, "sinkron.json")) }

    /** Diisi Main: daftar rekaman dan cara mengubah daftar di layar (dipanggil dari thread sinkron). */
    @Volatile var list: () -> List<Recording> = { emptyList() }
    @Volatile var onAdded: (Recording) -> Unit = {}
    @Volatile var onRemoved: (String) -> Unit = {}
    @Volatile var onChanged: (Recording) -> Unit = {}
    @Volatile var onEvent: (String) -> Unit = {}

    private val store = DeskStore()

    val server: SyncServer by lazy {
        SyncServer(store, ::deviceName) { Log.write("sinkron", it) }.also { s ->
            s.onPaired = { name -> onEvent(tr("HP $name terpasang. Sinkron berjalan otomatis.", "Phone $name paired. Sync runs automatically.")) }
            s.onSynced = { _ -> onEvent("") }
        }
    }

    fun deviceName(): String = runCatching { InetAddress.getLocalHost().hostName.substringBefore('.') }.getOrNull()
        ?.takeIf { it.isNotBlank() && it != "localhost" } ?: Platform.device

    fun startIfPaired() {
        if (book.peers().isNotEmpty()) Thread({ server.start() }, "notula-sinkron-mulai").apply { isDaemon = true }.start()
    }

    fun newPairing(): PairingInfo = server.newPairing()

    /** Kode QR ditutup tanpa HP baru: kunci dibuang; server berhenti bila tidak ada HP terpasang. */
    fun cancelPairing() {
        server.pendingKey = null
        if (book.peers().isEmpty()) server.stop()
    }

    fun unpair(id: String) {
        book.removePeer(id)
        if (book.peers().isEmpty() && server.pendingKey == null) server.stop()
    }
}

private class DeskStore : SyncStore {
    override val book: SyncBook get() = DeskSync.book
    override val tempDir: File get() = File(Paths.root, "sinkron-tmp")
    private val glossaryFile get() = File(Paths.root, "kamus.txt")

    private fun rec(id: String) = DeskSync.list().firstOrNull { it.id == id }

    override fun ids(): List<String> {
        // 0.3.4: folder pustaka yang hilang bukan berarti semua rekaman dihapus.
        check(Paths.library.isDirectory) { "Folder pustaka tidak ditemukan" }
        return DeskSync.list().map { it.id }
    }
    override fun unreadable(): Set<String> = Library.unloaded(Paths.library, DeskSync.list().mapTo(HashSet()) { it.id })
    override fun read(id: String): NotulaDocument? = rec(id)?.doc
    override fun audio(id: String): File? = rec(id)?.wav?.takeIf { it.isFile }
    override fun busy(id: String): Boolean = Jobs.isBusy(id)

    override fun write(id: String, doc: NotulaDocument, audio: File?) {
        val existing = rec(id)
        val dir = existing?.dir ?: File(Paths.library, id).apply { mkdirs() }
        // 0.3.4: rekaman yang rusak di komputer dipulihkan dari HP; berkas rusaknya tetap disimpan.
        if (existing == null) Library.keepBroken(dir)
        val wav = File(dir, "audio.wav")
        if (audio != null && audio.isFile) {
            val tmp = File(dir, "audio.sinkron.wav")
            runCatching { Audio.toMono16k(audio, tmp) }.recoverCatching { Audio.convertTo16k(audio, tmp) }.getOrThrow()
            if (!tmp.renameTo(wav)) { wav.delete(); tmp.renameTo(wav) }
        }
        val duration = doc.meta.durationMs.takeIf { it > 0 } ?: if (wav.isFile) Audio.durationMs(wav) else 0L
        val segments = if (existing == null) doc.segments else EditedSegments.restoreFlags(existing.doc.segments, doc.segments)
        val d = doc.copy(meta = doc.meta.copy(audioEntry = "audio.wav", durationMs = duration), segments = segments)
        if (existing != null) {
            existing.update { d }
            DeskSync.onChanged(existing)
        } else {
            val r = Recording(id, dir, d).also { it.save() }
            DeskSync.onAdded(r)
        }
    }

    override fun delete(id: String) {
        val r = rec(id) ?: return
        Jobs.cancel(id)
        // 0.3.4: masuk Sampah, tidak langsung hilang. Dilepas dari layar dulu supaya audionya tidak sedang dibuka.
        DeskSync.onRemoved(id)
        try { Trash.put(r) } catch (e: Exception) { DeskSync.onAdded(r); throw e }
    }

    override fun glossary(): List<GlossaryTerm> = runCatching {
        glossaryFile.readLines().mapNotNull { line ->
            val p = line.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
            if (p.isEmpty()) null else GlossaryTerm(p[0], p.drop(1))
        }
    }.getOrDefault(emptyList())

    override fun mergeGlossary(terms: List<GlossaryTerm>) {
        val merged = SyncLogic.union(glossary(), terms)
        glossaryFile.writeText(merged.joinToString("\n") { (listOf(it.term) + it.variants).joinToString("\t") { s -> s.replace('\t', ' ').replace('\n', ' ') } })
    }

    override fun requestJob(id: String, kind: String): String {
        val r = rec(id) ?: return tr("Rekaman belum ada di komputer.", "The recording is not on the computer yet.")
        if (!r.wav.isFile && r.doc.segments.isEmpty()) return tr("Rekaman tanpa audio dan transkrip.", "The recording has no audio or transcript.")
        val job = when (kind) {
            "rapikan" -> JobKind.REFINE
            "catatan" -> JobKind.NOTES
            "pembicara" -> JobKind.SPEAKERS
            else -> return tr("Permintaan tidak dikenal.", "Unknown request.")
        }
        if (r.doc.segments.isEmpty() && r.wav.isFile && job != JobKind.REFINE) Jobs.enqueue(r, JobKind.TRANSCRIBE)
        Jobs.enqueue(r, job)
        Log.write("sinkron", "HP meminta ${job.name} untuk ${r.id}")
        DeskSync.onEvent(tr("HP meminta ${job.label}: ${r.doc.meta.title}", "Phone requested ${job.label}: ${r.doc.meta.title}"))
        return tr("${job.label} masuk antrean di ${DeskSync.deviceName()}. Hasilnya ikut sinkron berikutnya.", "${job.label} queued on ${DeskSync.deviceName()}. The result comes with the next sync.")
    }

    override fun jobState(id: String): String? {
        Jobs.status?.takeIf { it.recordingId == id }?.let { return "${it.kind.label} ${(it.fraction * 100).toInt()}%" }
        return Jobs.pending.firstOrNull { it.first == id }?.let { tr("${it.second.label} menunggu", "${it.second.label} waiting") }
    }
}
