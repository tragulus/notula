package id.tragulus.kerani

import id.tragulus.kerani.speakers.LivePace
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LivePaceTest {
    @Test
    fun mengalahSaatTeksTertinggalDanLanjutSetelahTerkejar() {
        val p = LivePace()
        assertTrue(p.mayRun(2_000, hot = false))
        assertFalse(p.mayRun(3_000, hot = false))
        assertFalse(p.mayRun(2_000, hot = false)) // belum terkejar
        assertTrue(p.mayRun(1_000, hot = false))
        assertTrue(p.mayRun(2_000, hot = false))
    }

    @Test
    fun berhentiSaatPanas() {
        val p = LivePace()
        assertFalse(p.mayRun(0, hot = true))
        assertTrue(p.mayRun(0, hot = false))
    }
}
