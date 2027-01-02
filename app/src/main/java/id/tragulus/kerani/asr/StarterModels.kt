package id.tragulus.kerani.asr

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import java.io.File
import java.io.IOException

/**
 * Model yang ditawarkan saat aplikasi pertama dipasang: TinyASR Indonesia, model pembicara, lalu TinyASR Inggris. Baru
 * diunduh sesudah pengguna setuju. Bila terputus, dilanjutkan saat aplikasi dibuka lagi, kecuali sedang memakai paket
 * data. Sesudah lengkap sekali tidak pernah ditawarkan lagi, jadi model yang dihapus pengguna tetap terhapus.
 */
class StarterModels(private val marker: File, private val parts: List<Part>, private val log: (String) -> Unit = {}) {
    /** [download] melempar galat bila gagal. */
    class Part(val name: String, val bytes: Long, val installed: () -> Boolean, val download: suspend (onBytes: (Long) -> Unit) -> Unit)

    private val _state = MutableStateFlow<ModelState>(ModelState.Ready)
    /** [ModelState.Ready]: tidak ada yang perlu disiapkan. [ModelState.Missing]: menunggu pengguna. */
    val state: StateFlow<ModelState> = _state.asStateFlow()
    private val _ask = MutableStateFlow(false)
    /** Peringatan unduhan perlu ditampilkan (hanya sekali, pada pemasangan baru). */
    val ask: StateFlow<Boolean> = _ask.asStateFlow()
    private val mutex = Mutex()
    val totalBytes: Long get() = parts.sumOf { it.bytes }

    /** Panggil dari IO tiap aplikasi dibuka. [fresh]: belum ada rekaman maupun model. [metered]: memakai paket data. */
    suspend fun open(fresh: () -> Boolean, metered: () -> Boolean) {
        if (!marker.exists()) {
            if (!fresh()) return write(DONE)
            _state.value = ModelState.Missing
            _ask.value = true
            return
        }
        when (marker.readText()) {
            PENDING -> if (metered()) _state.value = ModelState.Missing else start()
            // Model bisa sudah lengkap lewat rekaman pertama atau Pengaturan.
            LATER -> if (parts.all { it.installed() }) write(DONE) else _state.value = ModelState.Missing
        }
    }

    fun later() {
        _ask.value = false
        write(LATER)
    }

    /** Pengguna setuju: unduh yang belum ada. */
    suspend fun start() {
        if (!mutex.tryLock()) return
        try {
            _ask.value = false
            write(PENDING)
            var before = 0L
            for (p in parts) {
                _state.value = ModelState.Downloading(before, totalBytes)
                if (!p.installed()) {
                    log("penyiapan: mengunduh ${p.name}")
                    var got = 0L
                    p.download { n ->
                        got += n
                        _state.value = ModelState.Downloading(before + got.coerceIn(0, p.bytes), totalBytes)
                    }
                    if (!p.installed()) throw IOException(p.name)
                }
                before += p.bytes
            }
            write(DONE)
            log("penyiapan: semua model siap")
            _state.value = ModelState.Ready
        } catch (e: Exception) {
            log("penyiapan gagal: ${e.message}")
            _state.value = ModelState.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            mutex.unlock()
        }
    }

    private fun write(s: String) {
        marker.parentFile?.mkdirs()
        marker.writeText(s)
    }

    private companion object {
        const val PENDING = "perlu"
        const val LATER = "nanti"
        const val DONE = "selesai"
    }
}
