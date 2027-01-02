package id.tragulus.kerani

import id.tragulus.kerani.asr.HallucinationFilter
import id.tragulus.kerani.speakers.SpeakerNames
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeakerNamesTest {
    private val a = floatArrayOf(1f, 0f, 0f)
    private val b = floatArrayOf(0f, 1f, 0f)

    @Test
    fun namaPenggunaBertahanWalauUrutannyaBerubah() {
        assertEquals(listOf("Shirley", "Fitra"), SpeakerNames.keep(listOf("Fitra" to a, "Shirley" to b), listOf(b, a)))
    }

    @Test
    fun namaBawaanDanOrangLainTidakDipakai() {
        assertEquals(listOf(null, null), SpeakerNames.keep(listOf("Speaker 1" to a, "Pembicara 2" to b), listOf(a, b)))
        assertEquals(listOf("Fitra", null), SpeakerNames.keep(listOf("Fitra" to a), listOf(a, a)))
        assertEquals(listOf(null), SpeakerNames.keep(listOf("Fitra" to floatArrayOf(1f, 0f)), listOf(a)))
    }

    @Test
    fun kreditSariKataDibuangTanpaUcapanSesudahnya() {
        assertEquals("Sama saya, Shirley", HallucinationFilter.clean("Sari kata oleh M.M.C Sama saya, Shirley"))
    }
}
