package id.tragulus.kerani

import id.tragulus.kerani.asr.Doubts
import id.tragulus.kerani.asr.TinyWord
import id.tragulus.kerani.asr.WordTimes
import id.tragulus.kerani.data.db.Segment
import id.tragulus.kerani.refine.TinySentenceMerger
import id.tragulus.kerani.speakers.LabelerState
import id.tragulus.kerani.speakers.SpeakerSpan
import id.tragulus.kerani.speakers.SpeakerTurns
import id.tragulus.kerani.speakers.Embeddings
import id.tragulus.kerani.speakers.VoiceLinker
import id.tragulus.kerani.speakers.VoiceReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class SpeakerTurnsTest {
    private val text = "berapa ekor owanya Pak, sekarang ada dua puluh ekor Pak"
    private val starts = List(10) { it * 500L }
    private val seg = Segment(
        id = 7, recordingId = 1, startMs = 10_000, endMs = 15_000, text = text,
        doubts = "0:owanya\n1:Pak", wordTimes = WordTimes.encode(starts, 0),
    )

    @Test
    fun questionAndAnswerInOneSentenceAreCutAtTheVoiceChange() {
        val p = SpeakerTurns.split(seg, listOf(SpeakerSpan(9_900, 12_000, 1), SpeakerSpan(12_000, 15_000, 0)))
        assertEquals(listOf("berapa ekor owanya Pak,", "sekarang ada dua puluh ekor Pak"), p.map { it.first.text })
        assertEquals(listOf(1, 0), p.map { it.second })
        assertEquals(listOf(7L, 0L), p.map { it.first.id })
        assertEquals(listOf(10_000L to 12_000L, 12_000L to 15_000L), p.map { it.first.startMs to it.first.endMs })
        // Kata meragukan ikut ke potongannya masing-masing.
        assertEquals("berapa ekor owanya(?) Pak,", Doubts.annotate(p[0].first.text, p[0].first.doubts))
        assertEquals("sekarang ada dua puluh ekor Pak(?)", Doubts.annotate(p[1].first.text, p[1].first.doubts))
        assertEquals("0,500,1000,1500,2000,2500", p[1].first.wordTimes)
    }

    @Test
    fun shortInterjectionEditedTextAndMissingTimesStayWhole() {
        val iya = listOf(SpeakerSpan(10_000, 12_000, 0), SpeakerSpan(12_000, 12_900, 1), SpeakerSpan(12_900, 15_000, 0))
        assertEquals(listOf(seg to 0), SpeakerTurns.split(seg, iya))
        val two = listOf(SpeakerSpan(10_000, 12_000, 1), SpeakerSpan(12_000, 15_000, 0))
        assertEquals(1, SpeakerTurns.split(seg.copy(edited = true), two).size)
        assertEquals(1, SpeakerTurns.split(seg.copy(wordTimes = ""), two).size)
        assertEquals(listOf(seg to null), SpeakerTurns.split(seg, emptyList()))
    }

    @Test
    fun bothEnginePathsGiveOneTimePerWord() {
        val m = TinySentenceMerger()
        m.add("berapa", 1_000, 1_200)
        m.add("ekor", 1_300, 1_500)
        val s = m.add("?", 1_500, 1_510).single()
        assertEquals("berapa ekor?", s.text)
        assertEquals(listOf(0L, 300L), WordTimes.of(s.text, s.wordTimes))
        val live = TinyWord.sentences(listOf(TinyWord("Dua", 400, 600), TinyWord("ekor.", 700, 900))).single()
        assertEquals("0,300", live.wordTimes)
        // Kamus menggabung dua kata: masih terpakai. Teks yang sudah lain sama sekali: tidak.
        assertEquals(9, WordTimes.of("satu dua tiga empat lima enam tujuh delapan sembilan", seg.wordTimes)!!.size)
        assertNull(WordTimes.of("satu dua", seg.wordTimes))
    }

    /** Arah di bidang datar; cos selisih sudut = kemiripan. */
    private fun v(deg: Double) = floatArrayOf(cos(Math.toRadians(deg)).toFloat(), sin(Math.toRadians(deg)).toFloat())

    @Test
    fun aChainOfSimilarVoicesDoesNotCollapseIntoOnePerson() {
        // Tetangga berselisih 30° (0,87) tetapi ujungnya 150°.
        val voices = List(6) { v(it * 30.0) }
        val people = VoiceLinker.link(voices.indices.map { SpeakerSpan(it * 180_000L, it * 180_000L + 60_000, it) }, voices)
        assertTrue(people.of.distinct().size >= 2)
        assertTrue(people.of.first() != people.of.last())
    }

    @Test
    fun samePersonAcrossWindowsIsOneAndCrumbsAreAbsorbed() {
        val voices = listOf(v(0.0), v(90.0), v(10.0), v(95.0), v(60.0))
        val lengths = listOf(60_000L, 50_000L, 60_000L, 40_000L, 2_000L)
        val p = VoiceLinker.link(lengths.mapIndexed { i, d -> SpeakerSpan(i * 90_000L, i * 90_000L + d, i) }, voices)
        assertEquals(p.of[0], p.of[2])
        assertEquals(p.of[1], p.of[3])
        assertEquals(p.of[1], p.of[4])
        assertEquals(p.of.toSet(), p.centroids.keys)
    }

    @Test
    fun roomThatMakesEveryVoiceAlikeStillKeepsPeopleApart() {
        // Komponen bersama (ruangan) membuat dua orang 0,7 mirip, di atas batas tetap 0,65.
        fun inRoom(person: Int, wobble: Double) = Embeddings.normalize(
            floatArrayOf(1.53f, if (person == 0) 1f else 0f, if (person == 1) 1f else 0f, wobble.toFloat()),
        )
        val voices = List(10) { inRoom(it % 2, if (it % 4 < 2) 0.2 else -0.2) }
        assertTrue(Embeddings.cosine(voices[0], voices[1]) > VoiceLinker.LINK_THRESHOLD)
        val p = VoiceLinker.link(voices.indices.map { SpeakerSpan(it / 2 * 180_000L + it % 2 * 60_000L, it / 2 * 180_000L + it % 2 * 60_000L + 50_000, it) }, voices)
        assertEquals(List(10) { it % 2 }, p.of.toList())
        // Satu orang saja tetap satu orang.
        val one = voices.filterIndexed { i, _ -> i % 2 == 0 }
        assertEquals(1, VoiceLinker.link(one.indices.map { SpeakerSpan(it * 180_000L, it * 180_000L + 50_000, it) }, one).of.distinct().size)
    }

    @Test
    fun voiceReportHoldsSimilarityAndTimesOnly() {
        val st = LabelerState(0, listOf(SpeakerSpan(1_000, 3_500, 0), SpeakerSpan(4_000, 4_200, 2)), listOf(v(0.0), v(0.0), v(90.0)))
        val one = VoiceReport.code(1f)
        val zero = VoiceReport.code(0f)
        assertEquals(listOf("ukur 7 asli mirip n=3 $one/$zero$zero", "ukur 7 asli kapan 0:10+25 2:40+2"), VoiceReport.lines("7 asli", st))
    }
}
