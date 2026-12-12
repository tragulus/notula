package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.importer.Checkpoints
import com.nousfercorp.triferNoter.importer.JobEnd
import com.nousfercorp.triferNoter.speakers.LabelerState
import com.nousfercorp.triferNoter.speakers.SpeakerSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Notula 0.2.13: proses yang "dimatikan" di tengah jalan lalu dijalankan lagi harus melanjutkan dari titik simpan
 * dan menghasilkan hasil yang sama dengan proses yang tidak pernah terputus. Kematian proses ditiru dengan
 * melempar [ProcessDeath] tanpa pembersihan apa pun; yang tersisa hanya berkas titik simpan di disk, persis seperti
 * saat HP menghentikan Notula.
 */
class ResumeTest {
    private class ProcessDeath : RuntimeException()

    private fun tmp(): File = File.createTempFile("notula-ckpt", ".bin").apply { delete(); deleteOnExit() }

    private fun write(f: File, b: ByteArray) {
        val t = File(f.path + ".tmp")
        t.writeBytes(b)
        if (!t.renameTo(f)) { f.delete(); t.renameTo(f) }
    }

    // ------------------------------------------------------------------ Rapikan

    private fun fakeChunk(i: Int) = listOf(
        Checkpoints.RefineSeg(i * 20_000L, i * 20_000L + 8_000, "potongan $i a"),
        Checkpoints.RefineSeg(i * 20_000L + 9_000, i * 20_000L + 18_000, "potongan $i b"),
    )

    /** Tiruan putaran Rapikan: muat titik simpan, proses potongan, simpan tiap [saveEvery] potongan. */
    private fun runRefine(f: File, chunks: Int, killAt: Int?, saveEvery: Int, startedFrom: MutableList<Int>): List<Checkpoints.RefineSeg> {
        val c = if (f.exists()) Checkpoints.decodeRefine(f.readBytes())?.takeIf { it.chunkCount == chunks } else null
        val fresh = ArrayList(c?.segments.orEmpty())
        val start = c?.next ?: 0
        startedFrom += start
        for (i in start until chunks) {
            if (i == killAt) throw ProcessDeath()
            fresh += fakeChunk(i)
            if ((i + 1) % saveEvery == 0) write(f, Checkpoints.encodeRefine(Checkpoints.Refine(chunks, i + 1, fresh)))
        }
        return fresh
    }

    @Test
    fun refineKilledThreeTimesResumesAndMatchesUninterrupted() {
        val chunks = 60
        val expected = (0 until chunks).flatMap(::fakeChunk)
        val f = tmp()
        val starts = ArrayList<Int>()
        var result: List<Checkpoints.RefineSeg>? = null
        for (kill in listOf(11, 29, 47, null)) {
            try {
                result = runRefine(f, chunks, kill, saveEvery = 3, startedFrom = starts)
            } catch (_: ProcessDeath) {
                // proses mati: tidak ada pembersihan, hanya titik simpan yang tertinggal
            }
        }
        assertEquals(expected, result)
        // Tiap jalan ulang mulai dari titik simpan terakhir (kelipatan 3 di bawah titik mati), bukan dari 0.
        assertEquals(listOf(0, 9, 27, 45), starts)
        assertEquals(1f, Checkpoints.peekRefineFraction(f.readBytes().copyOf(32)), 1e-6f)
    }

    @Test
    fun refineCheckpointWithDifferentChunkPlanIsIgnored() {
        val f = tmp()
        write(f, Checkpoints.encodeRefine(Checkpoints.Refine(10, 5, fakeChunk(0))))
        val starts = ArrayList<Int>()
        runRefine(f, chunks = 12, killAt = null, saveEvery = 1, startedFrom = starts)
        assertEquals(listOf(0), starts)
    }

    @Test
    fun refineCheckpointFrom0211StillReads() {
        // Format persis seperti RefineService 0.2.11 menulisnya.
        val bos = ByteArrayOutputStream()
        DataOutputStream(bos).use { o ->
            o.writeInt(0x4E525031); o.writeInt(40); o.writeInt(17); o.writeInt(1)
            o.writeLong(1000); o.writeLong(2000); o.writeUTF("halo")
        }
        val c = Checkpoints.decodeRefine(bos.toByteArray())!!
        assertEquals(40, c.chunkCount)
        assertEquals(17, c.next)
        assertEquals(listOf(Checkpoints.RefineSeg(1000, 2000, "halo")), c.segments)
    }

    // ------------------------------------------------------------------ Kenali pembicara

    private val window = 3L * 60 * 16_000

    /** Tiruan putaran jendela SpeakerLabeler: titik simpan setelah tiap jendela. */
    private fun runSpeakers(f: File, total: Long, killAtWindow: Int?, startedAt: MutableList<Long>): List<SpeakerSpan> {
        val wavLen = 44 + total * 2
        val resume = if (f.exists()) Checkpoints.decodeSpeakers(f.readBytes())?.takeIf { it.wavLength == wavLen }?.state else null
        val spans = ArrayList(resume?.spans.orEmpty())
        val centroids = ArrayList(resume?.centroids.orEmpty())
        val weights = ArrayList(resume?.weights.orEmpty())
        var offset = resume?.offset ?: 0L
        startedAt += offset
        while (offset < total) {
            val w = (offset / window).toInt()
            if (w == killAtWindow) throw ProcessDeath()
            val n = minOf(window, total - offset)
            val ms = offset * 1000 / 16_000
            spans += SpeakerSpan(ms, ms + 5_000, w % 3)
            if (centroids.size < 3) { centroids += floatArrayOf(w.toFloat(), 1f); weights += 1 }
            offset += n
            write(f, Checkpoints.encodeSpeakers(Checkpoints.Speakers(wavLen, 0.5f, LabelerState(offset, spans.toList(), centroids.toList(), weights.toList()))))
        }
        return spans
    }

    @Test
    fun speakersKilledMidWindowLosesAtMostOneWindow() {
        val total = 94L * 60 * 16_000 // 1 j 34 mnt, seperti rekaman uji Tuan
        val f = tmp()
        val expected = runSpeakers(tmp(), total, null, ArrayList())
        val starts = ArrayList<Long>()
        var result: List<SpeakerSpan>? = null
        for (kill in listOf(7, 20, null)) {
            try { result = runSpeakers(f, total, kill, starts) } catch (_: ProcessDeath) {}
        }
        assertEquals(expected, result)
        assertEquals(listOf(0L, 7 * window, 20 * window), starts)
        val head = f.readBytes().copyOf(32)
        assertEquals(1f, Checkpoints.peekSpeakersFraction(head), 1e-6f)
    }

    // ------------------------------------------------------------------ transkripsi pertama

    /** Ucapan di audio (ms), dipisah jeda. Mesin tiruan hanya mengeluarkan ucapan yang dimulai di/atau setelah titik mulai. */
    private val utterances = (0 until 400).map { i -> (i * 13_000L) to (i * 13_000L + 9_500) }

    private fun runTranscript(db: MutableList<Pair<Long, Long>>, killAfter: Int?, starts: MutableList<Long>) {
        val total = 400L * 13_000 * 16
        val from = Checkpoints.transcriptResumeSample(db.map { it.second }, total)
        starts += from
        val fromMs = from / 16
        var emitted = 0
        for (u in utterances.filter { it.first >= fromMs }) {
            if (killAfter != null && emitted == killAfter) throw ProcessDeath()
            db += u // disimpan satu per satu, seperti segmen di basis data
            emitted++
        }
    }

    @Test
    fun firstTranscriptionResumesFromLastSavedSegmentWithoutLossOrDuplicates() {
        val db = ArrayList<Pair<Long, Long>>()
        val starts = ArrayList<Long>()
        for (kill in listOf(57, 120, 3, null)) {
            try { runTranscript(db, kill, starts) } catch (_: ProcessDeath) {}
        }
        assertEquals(utterances, db)
        assertEquals(0L, starts.first())
        assertTrue(starts.drop(1).all { it > 0 })
        assertEquals(starts, starts.sorted())
    }

    @Test
    fun transcriptResumeSampleIsClampedAndStartsAtZeroWithoutSegments() {
        assertEquals(0L, Checkpoints.transcriptResumeSample(emptyList(), 1_000))
        assertEquals(1_000L, Checkpoints.transcriptResumeSample(listOf(999_999L), 1_000))
        assertEquals(16_000L, Checkpoints.transcriptResumeSample(listOf(500L, 1_000L), 10_000_000))
    }

    // ------------------------------------------------------------------ kapan kemajuan dihapus

    @Test
    fun onlySuccessOrUsersDiscardDeletesProgress() {
        val sys = JobEnd.of(success = false, userCancelled = false, discardRequested = false, failed = false)
        val stall = JobEnd.of(success = false, userCancelled = false, discardRequested = false, failed = true)
        val keep = JobEnd.of(success = false, userCancelled = true, discardRequested = false, failed = false)
        val discard = JobEnd.of(success = false, userCancelled = true, discardRequested = true, failed = false)
        val ok = JobEnd.of(success = true, userCancelled = false, discardRequested = false, failed = false)
        assertEquals(JobEnd.SYSTEM_STOP, sys)
        assertTrue(sys.keepCheckpoint && sys.autoResume)
        assertTrue(stall.keepCheckpoint)
        assertFalse(stall.autoResume)
        assertTrue(keep.keepCheckpoint)
        assertFalse(keep.autoResume)
        assertFalse(discard.keepCheckpoint)
        assertFalse(ok.keepCheckpoint)
    }
}
