package com.nousfercorp.triferNoter.importer

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

enum class JobKind {
    /** Mentranskripsi berkas audio yang diimpor. */
    TRANSCRIBE,

    /** Merapikan transkrip yang sudah ada dengan Whisper. */
    REFINE,

    /** Notula: mengenali pembicara. */
    SPEAKERS,
}

/** Tahap impor yang sedang berjalan; label dan ETA kartu mengikuti tahap ini, bukan persen total. */
enum class JobStage {
    /** Mendekode berkas sumber sambil mentranskrip (pipeline satu pass). */
    DECODING,

    /** Mentranskrip WAV yang sudah terdekode. */
    TRANSCRIBING,
}

/**
 * [startedAt] = waktu mulai (elapsedRealtime) agar kartu bisa menampilkan lama berjalan.
 * Notula 0.2.13: [resumedFrom] > 0 berarti proses melanjutkan titik simpan dari persen itu.
 * [stageStartedAt]/[stageStartFraction] = titik awal tahap berjalan, dasar ETA per tahap.
 */
data class JobState(
    val kind: JobKind,
    val fraction: Float,
    val startedAt: Long = SystemClock.elapsedRealtime(),
    val resumedFrom: Float = 0f,
    val stage: JobStage = JobStage.TRANSCRIBING,
    val stageStartedAt: Long = startedAt,
    val stageStartFraction: Float = fraction,
)

/** Perkiraan sisa (menit) dari laju tahap berjalan; null bila datanya belum cukup untuk dipercaya. */
object JobEta {
    fun leftMinutes(stageElapsedSec: Long, stageStartFraction: Float, fraction: Float): Int? {
        val gained = fraction - stageStartFraction
        if (stageElapsedSec < 60 || gained < 0.01f || fraction >= 1f) return null
        return (stageElapsedSec / 60f * (1f - fraction) / gained).toInt().coerceAtLeast(1)
    }
}

/**
 * Jembatan status antara layanan latar (impor, rapikan, pembicara) dan UI: kemajuan per rekaman.
 *
 * Notula 0.2.6: pembatalan dicatat di sini juga. [cancel] langsung menghapus kartu dan menandai rekaman, sehingga
 * laporan kemajuan yang datang belakangan diabaikan dan layanan bisa melihat pembatalan walau intent Batal tidak
 * sampai. [begin] membuka lagi rekaman itu untuk proses baru.
 */
object ImportController {
    private val _progress = MutableStateFlow<Map<Long, JobState>>(emptyMap())
    val progress: StateFlow<Map<Long, JobState>> = _progress.asStateFlow()
    private val cancelledIds = ConcurrentHashMap.newKeySet<Long>()

    fun isActive(id: Long): Boolean = _progress.value.containsKey(id)

    fun hasAny(): Boolean = _progress.value.isNotEmpty()

    fun isCancelled(id: Long): Boolean = id in cancelledIds

    /** Proses baru untuk [id] dimulai (atau diantrekan). */
    fun begin(id: Long, kind: JobKind, from: Float = 0f) {
        cancelledIds.remove(id)
        val f = from.coerceIn(0f, 1f)
        _progress.update { it + (id to JobState(kind, f, resumedFrom = f)) }
    }

    /** Notula 0.2.13: titik lanjut baru diketahui setelah layanan membaca data (mis. transkripsi pertama). */
    fun resumed(id: Long, kind: JobKind, from: Float) {
        if (id in cancelledIds) return
        val f = from.coerceIn(0f, 1f)
        _progress.update { m ->
            val started = m[id]?.startedAt ?: SystemClock.elapsedRealtime()
            m + (id to JobState(kind, f, started, f))
        }
    }

    fun set(id: Long, fraction: Float, kind: JobKind = JobKind.TRANSCRIBE, stage: JobStage? = null) {
        if (id in cancelledIds) return
        _progress.update { m ->
            val old = m[id]
            val started = old?.startedAt ?: SystemClock.elapsedRealtime()
            // Kemajuan tidak pernah mundur di bawah titik lanjut.
            val f = maxOf(fraction.coerceIn(0f, 1f), old?.resumedFrom ?: 0f)
            val newStage = stage ?: old?.stage ?: JobStage.TRANSCRIBING
            // Ganti tahap: ETA dihitung ulang dari laju tahap baru, bukan ekstrapolasi tahap sebelumnya.
            val stageChanged = old == null || newStage != old.stage
            m + (id to JobState(
                kind, f, started, old?.resumedFrom ?: 0f, newStage,
                if (stageChanged) SystemClock.elapsedRealtime() else old.stageStartedAt,
                if (stageChanged) f else old.stageStartFraction,
            ))
        }
    }

    fun clear(id: Long) = _progress.update { it - id }

    /** Batal dari UI: kartu langsung hilang, laporan berikutnya untuk [id] diabaikan sampai [begin]. */
    fun cancel(id: Long) {
        cancelledIds.add(id)
        clear(id)
    }

    /** Semua proses yang tampil saat ini, untuk "Hentikan semua proses". */
    fun cancelAll(): Map<Long, JobState> {
        val jobs = _progress.value
        cancelledIds.addAll(jobs.keys)
        _progress.update { it - jobs.keys }
        return jobs
    }
}
