package id.tragulus.notula.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.io.path.createTempDirectory

class NotulaFileTest {
    private fun sample() = NotulaDocument(
        meta = RecordingMeta(
            title = "Rapat \"PRIS\" Badak\nJawa",
            createdAtEpochMs = 1_767_000_000_000,
            durationMs = 5_640_000,
            sourceDevice = "HP",
        ),
        segments = listOf(
            TranscriptSegment(0, 2_000, "Selamat pagi.", speakerId = 0),
            TranscriptSegment(2_000, 4_000, "Kubangan aktif.", speakerId = 1, source = "rapikan"),
            TranscriptSegment(4_000, 5_000, "   ", speakerId = 2),
        ),
        speakers = listOf(
            Speaker(0, "TSI", floatArrayOf(0.1f, 0.2f)),
            Speaker(1, "Pembicara 2"),
            Speaker(2, "Pembicara 3"),
        ),
        notes = MeetingNotes(
            summary = "Ringkas",
            decisions = listOf("Lanjut"),
            actionItems = listOf(ActionItem("Kirim draf", owner = "TSI", dueEpochMs = 123L)),
            fieldNotes = listOf(FieldNote(60_000, "Di transek 12", latitude = -2.7, longitude = 111.6)),
        ),
    )

    @Test
    fun roundTrip() {
        val doc = sample()
        val out = ByteArrayOutputStream()
        NotulaFile.write(doc, null, out)
        val back = NotulaFile.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(doc.meta, back.meta)
        assertEquals(doc.segments, back.segments)
        assertEquals(doc.speakers, back.speakers)
        assertEquals(doc.notes, back.notes)
    }

    @Test
    fun bahasaCatatanIkutTersimpan() {
        val doc = sample().let { it.copy(notes = it.notes.copy(language = "en")) }
        val out = ByteArrayOutputStream()
        NotulaFile.write(doc, null, out)
        assertEquals("en", NotulaFile.read(ByteArrayInputStream(out.toByteArray())).notes.language)
    }

    @Test
    fun pesertaHanyaYangBicara() {
        val names = sample().speakingParticipants.map { it.name }
        assertEquals(listOf("TSI", "Pembicara 2"), names)
    }

    @Test
    fun audioIkutDanBisaDiekstrak() {
        val dir = createTempDirectory("notula-test").toFile()
        val audio = File(dir, "audio.wav").apply { writeBytes(ByteArray(100) { it.toByte() }) }
        val out = ByteArrayOutputStream()
        NotulaFile.write(sample(), audio, out)
        val dest = File(dir, "keluar.wav")
        assertTrue(NotulaFile.extractAudio(ByteArrayInputStream(out.toByteArray()), "audio.wav", dest))
        assertTrue(audio.readBytes().contentEquals(dest.readBytes()))
    }
}

class DiarizationPostProcessTest {
    @Test
    fun gabungMiripDanKecilLaluNomorUlang() {
        val centroids = listOf(
            floatArrayOf(1f, 0f),      // pembicara utama A
            floatArrayOf(0.99f, 0.1f), // pecahan A (mirip)
            floatArrayOf(0f, 1f),      // pembicara B, bicara sebentar
            floatArrayOf(0f, 1f),      // B lagi di jendela lain
        )
        val spans = listOf(
            SpeakerSpan(0, 60_000, 0),
            SpeakerSpan(60_000, 90_000, 1),
            SpeakerSpan(90_000, 95_000, 2),
            SpeakerSpan(95_000, 130_000, 3),
        )
        val (out, cents) = DiarizationPostProcess.consolidate(spans, centroids)
        assertEquals(2, cents.size)
        assertEquals(listOf(0, 0, 1, 1), out.map { it.speaker })
    }

    @Test
    fun speakerForTumpangTindihTerbesar() {
        val spans = listOf(SpeakerSpan(0, 1_000, 0), SpeakerSpan(1_000, 3_000, 1))
        assertEquals(1, DiarizationPostProcess.speakerFor(spans, 900, 2_000))
    }
}
