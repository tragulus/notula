package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.asr.LiveReplay
import com.nousfercorp.triferNoter.data.db.Segment
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveReplayTest {
    private fun seg(id: Long, start: Long, end: Long, text: String, edited: Boolean = false) =
        Segment(id = id, recordingId = 1, startMs = start, endMs = end, text = text, edited = edited)

    private fun found(vararg s: Segment) = LiveReplay.find(s.toList()).map { it.id }

    @Test
    fun `salinan utuh di akhir rekaman ditemukan`() {
        val a = seg(1, 0, 4_000, "Wilayah Parigi pada Kamis")
        val b = seg(2, 4_200, 9_000, "setelah hujan deras.")
        assertEquals(listOf(3L), found(a, b, seg(3, 0, 9_000, "Wilayah Parigi, pada Kamis setelah hujan deras.")))
        // Rekaman sangat pendek: satu potongan dan satu salinannya; hanya satu yang dibuang.
        assertEquals(1, found(a, a.copy(id = 9)).size)
    }

    @Test
    fun `transkrip biasa dan suntingan tidak disentuh`() {
        val a = seg(1, 0, 4_000, "Ya.")
        val b = seg(2, 4_200, 9_000, "Ya.")
        assertEquals(emptyList<Long>(), found(a, b))
        assertEquals(emptyList<Long>(), found(a, b, seg(3, 0, 9_000, "Ya, ya.", edited = true)))
        assertEquals(emptyList<Long>(), found(a, b, seg(3, 0, 9_000, "Ya, ya, betul.")))
    }
}
