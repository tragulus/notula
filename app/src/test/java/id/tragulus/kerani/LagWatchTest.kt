package id.tragulus.kerani

import id.tragulus.kerani.asr.HallucinationFilter
import id.tragulus.kerani.asr.LagWatch
import id.tragulus.kerani.speakers.SpeakerNames
import org.junit.Assert.assertEquals
import org.junit.Test

class LagWatchTest {
    private fun behind(vararg lags: Long) = LagWatch().apply { lags.forEach(::update) }.fellBehind

    @Test
    fun antreanSaatMesinDimuatBukanTertinggal() {
        assertEquals(false, behind(6_300, 4_000, 400, 0, 900, 3_300, 0))
    }

    @Test
    fun tertinggalSesudahTerkejar() {
        // Urutan antrean dari HP nyata, 2 Jan 2027, layar mati.
        assertEquals(true, behind(4_300, 200, 3_300, 0, 5_200, 0))
        assertEquals(true, behind(400, 43_300, 0))
    }

    @Test
    fun tidakPernahTerkejar() {
        assertEquals(true, behind(8_000, 15_000, 30_000))
    }

    @Test
    fun hanyaNamaOrangYangJadiPeserta() {
        assertEquals(listOf("Shirley", "Fitra"), SpeakerNames.known(listOf("Speaker 1", "Shirley", " Fitra ", "Pembicara 3", "Shirley", "")))
    }

    @Test
    fun hanyaUcapanTerimaKasih() {
        for (t in listOf("Terima kasih.", "Terima kasih. Terima kasih. Terima kasih.", "Thank you.")) assertEquals(true, HallucinationFilter.isOnlyThanks(t))
        for (t in listOf("Terima kasih, Mas.", "Baik, terima kasih.", "", "Ya.")) assertEquals(false, HallucinationFilter.isOnlyThanks(t))
    }
}
