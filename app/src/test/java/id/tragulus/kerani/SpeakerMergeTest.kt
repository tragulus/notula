package id.tragulus.kerani

import id.tragulus.kerani.data.db.Segment
import id.tragulus.kerani.data.db.SpeakerName
import id.tragulus.kerani.speakers.SpeakerMerge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeakerMergeTest {
    private fun seg(id: Long, from: Long, to: Long, sp: Int?) = Segment(id, 1, from, to, "halo", speaker = sp)
    private val rows = SpeakerMerge.rows(
        listOf(seg(1, 0, 2_000, 0), seg(2, 2_000, 30_000, 1), seg(3, 30_000, 35_000, 0), seg(4, 35_000, 36_000, 2), seg(5, 36_000, 99_000, null)),
    )

    @Test
    fun rowsAreSortedByTalkTimeWithAShortSample() {
        assertEquals(listOf(1, 0, 2), rows.map { it.speaker })
        assertEquals(listOf(28_000L, 7_000L, 1_000L), rows.map { it.talkMs })
        assertEquals(2_000L to 10_000L, rows[0].sampleStartMs to rows[0].sampleEndMs)
        assertEquals(30_000L to 35_000L, rows[1].sampleStartMs to rows[1].sampleEndMs)
    }

    @Test
    fun mergeKeepsTheNamedPersonElseTheOneWhoTalksMost() {
        val plain = listOf(SpeakerName(1, 0, "Pembicara 1"), SpeakerName(1, 1, "Pembicara 2"))
        assertEquals(1, SpeakerMerge.target(setOf(0, 1, 2), rows, plain))
        assertEquals(2, SpeakerMerge.target(setOf(0, 1, 2), rows, plain + SpeakerName(1, 2, "Ibu Rini")))
        assertEquals(0, SpeakerMerge.target(setOf(0, 2), rows, plain))
        assertNull(SpeakerMerge.target(emptySet(), rows, plain))
    }
}
