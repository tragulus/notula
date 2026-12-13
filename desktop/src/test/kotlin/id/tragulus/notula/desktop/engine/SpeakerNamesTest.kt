package id.tragulus.notula.desktop.engine

import id.tragulus.notula.core.ActionItem
import id.tragulus.notula.core.MeetingNotes
import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.RecordingMeta
import id.tragulus.notula.core.Speaker
import id.tragulus.notula.core.TranscriptSegment
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeakerNamesTest {
    private val doc = NotulaDocument(
        meta = RecordingMeta(title = "Rapat", createdAtEpochMs = 0, durationMs = 9000),
        segments = listOf(
            TranscriptSegment(0, 3000, "Halo", speakerId = 0),
            TranscriptSegment(3000, 6000, "Ya", speakerId = 1),
            TranscriptSegment(6000, 9000, "Lanjut", speakerId = 10),
        ),
        speakers = listOf(Speaker(0, "Pembicara 1"), Speaker(1, "Pembicara 2"), Speaker(10, "Pembicara 11")),
        notes = MeetingNotes(
            summary = "Pembicara 1 membuka rapat; Pembicara 11 menutup.",
            decisions = listOf("Usul Pembicara 1 diterima"),
            actionItems = listOf(ActionItem("Kirim TOR", owner = "Pembicara 1")),
        ),
    )

    @Test
    fun renameAppliesToSpeakerNotesAndOwners() {
        val d = SpeakerNames.apply(doc, 0, "Bu Ika")
        assertEquals("Bu Ika", d.speakers.first { it.id == 0 }.name)
        assertEquals("Bu Ika membuka rapat; Pembicara 11 menutup.", d.notes.summary)
        assertEquals("Usul Bu Ika diterima", d.notes.decisions[0])
        assertEquals("Bu Ika", d.notes.actionItems[0].owner)
        assertEquals("Bu Ika", Export.speakerName(d, 0))
        assertEquals(doc.segments, d.segments)
    }

    @Test
    fun renameAgainAndBackToDefault() {
        val d = SpeakerNames.apply(SpeakerNames.apply(doc, 0, "Bu Ika"), 0, "Ika")
        assertEquals("Ika", d.notes.actionItems[0].owner)
        val back = SpeakerNames.apply(d, 0, "")
        assertEquals("Pembicara 1", Export.speakerName(back, 0))
        assertEquals("Pembicara 1", back.notes.actionItems[0].owner)
    }

    @Test
    fun speakerWithoutEntryGetsOne() {
        val d = SpeakerNames.apply(doc.copy(speakers = emptyList()), 1, "Pak Agil")
        assertEquals(listOf(Speaker(1, "Pak Agil")), d.speakers)
    }
}
