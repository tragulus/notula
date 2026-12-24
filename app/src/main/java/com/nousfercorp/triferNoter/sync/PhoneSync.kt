package com.nousfercorp.triferNoter.sync

import android.content.Context
import android.os.Build
import com.nousfercorp.triferNoter.NoterApp
import com.nousfercorp.triferNoter.util.ProcessLog
import id.tragulus.notula.core.sync.PairingInfo
import id.tragulus.notula.core.sync.SyncBook
import id.tragulus.notula.core.sync.SyncClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Notula 0.3.0: sinkron HP dengan komputer lewat Wi-Fi lokal. HP yang memulai: saat app dibuka atau kembali tampil,
 * tiap 5 menit selama app tampil, setelah meminta komputer memproses, dan lewat tombol Sinkronkan sekarang.
 */
object PhoneSync {
    data class State(
        val paired: Boolean = false,
        val deskName: String = "",
        val running: Boolean = false,
        val progress: String = "",
        val lastSync: Long = 0L,
        val message: String = "",
        val failed: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val mutex = Mutex()
    @Volatile private var storeRef: AndroidSyncStore? = null

    @Synchronized
    fun store(context: Context): AndroidSyncStore = storeRef ?: run {
        val app = context.applicationContext
        val db = (app as NoterApp).container.database
        AndroidSyncStore(app, db, SyncBook(File(app.filesDir, "sinkron/sinkron.json"))).also { storeRef = it; publish(it) }
    }

    private fun publish(s: AndroidSyncStore, running: Boolean = false, progress: String = "", failed: Boolean = _state.value.failed, message: String? = null) {
        val b = s.book
        _state.value = State(
            paired = b.pairing != null,
            deskName = b.pairing?.name.orEmpty(),
            running = running,
            progress = progress,
            lastSync = b.lastSync,
            message = message ?: b.lastMessage,
            failed = failed,
        )
    }

    fun refresh(context: Context) = publish(store(context))

    private val deviceName: String get() = "HP ${Build.MODEL}".trim()

    /** Pasangkan dengan teks kode QR (hasil pindai atau tempel). Mengembalikan pesan untuk layar. */
    suspend fun pair(context: Context, text: String): String {
        val info = PairingInfo.parse(text) ?: return "Bukan kode pasangan Kerani. Buka Pengaturan › HP › Pasangkan HP di komputer."
        return run(context) { s, progress -> SyncClient(s, deviceName) { ProcessLog.log("sinkron", it) }.pair(info, progress) }
    }

    /** Sinkron sekarang; [quiet] = sinkron otomatis yang tidak mengubah pesan bila komputer tidak ditemukan. */
    suspend fun syncNow(context: Context, quiet: Boolean = false): String {
        val s = store(context)
        if (s.book.pairing == null) return "Belum dipasangkan dengan komputer"
        if (quiet && mutex.isLocked) return ""
        return run(context, quiet) { st, progress -> SyncClient(st, deviceName) { ProcessLog.log("sinkron", it) }.sync(progress) }
    }

    private suspend fun run(
        context: Context,
        quiet: Boolean = false,
        block: (AndroidSyncStore, (String) -> Unit) -> SyncClient.Result,
    ): String = mutex.withLock {
        val s = store(context)
        publish(s, running = true, progress = "Menyambung…")
        withContext(Dispatchers.IO) {
            val r = runCatching { block(s) { p -> publish(s, running = true, progress = p) } }
            r.fold(
                onSuccess = { res ->
                    val msg = res.summary + res.jobs.joinToString("") { "\n$it" }
                    publish(s, failed = false, message = msg)
                    msg
                },
                onFailure = { e ->
                    val msg = e.message ?: e.javaClass.simpleName
                    ProcessLog.log("sinkron", "gagal: ${e.javaClass.simpleName} $msg")
                    if (quiet) { publish(s); "" } else {
                        s.book.finish(msg, ok = false)
                        publish(s, failed = true, message = msg)
                        msg
                    }
                },
            )
        }
    }

    fun unpair(context: Context) {
        val s = store(context)
        s.book.unpairAll()
        publish(s, failed = false, message = "")
    }

    /** Minta komputer menjalankan Rapikan ("rapikan") atau Catatan rapat ("catatan") untuk rekaman HP [recordingId]. */
    suspend fun requestJob(context: Context, recordingId: Long, kind: String): String {
        val s = store(context)
        val id = withContext(Dispatchers.IO) { s.syncIdOf(recordingId) }
        s.book.addJob(id, kind)
        return syncNow(context)
    }

    /** Keadaan proses di komputer untuk rekaman HP [recordingId] menurut sinkron terakhir, atau null. */
    fun remoteJob(context: Context, recordingId: Long): String? {
        val s = store(context)
        return s.book.syncOf(recordingId.toString())?.let { s.book.remoteJob(it) }
    }
}
