package id.tragulus.kerani

import id.tragulus.kerani.asr.ModelState
import id.tragulus.kerani.asr.StarterModels
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class StarterModelsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val have = mutableSetOf<String>()
    private val fetched = mutableListOf<String>()
    private var offline = ""

    private fun setup() = StarterModels(
        tmp.root.resolve("penyiapan"),
        listOf("id", "suara", "en").map { n ->
            StarterModels.Part(n, 10, { n in have }) { onBytes ->
                fetched += n
                onBytes(5)
                if (offline == n) throw IOException("putus")
                have += n
            }
        },
    )

    @Test
    fun pasangBaruBertanyaDulu() = runBlocking<Unit> {
        val s = setup()
        s.open({ true }, { false })
        assertTrue(s.ask.value && fetched.isEmpty())
        s.start()
        assertEquals(ModelState.Ready, s.state.value)
        assertEquals(listOf("id", "suara", "en"), fetched)
        // Model yang dihapus pengguna tidak ditawarkan lagi, walau aplikasi tampak kosong.
        have.clear()
        setup().apply { open({ true }, { false }); assertTrue(!ask.value && state.value == ModelState.Ready) }
        assertEquals(3, fetched.size)
    }

    @Test
    fun nantiTidakMengunduhDanTidakBertanyaLagi() = runBlocking<Unit> {
        setup().apply { open({ true }, { false }); later() }
        setup().apply { open({ false }, { false }); assertTrue(!ask.value && state.value == ModelState.Missing) }
        assertTrue(fetched.isEmpty())
        have += listOf("id", "suara", "en")
        setup().apply { open({ false }, { false }); assertEquals(ModelState.Ready, state.value) }
    }

    @Test
    fun terputusDilanjutkanKecualiLewatPaketData() = runBlocking<Unit> {
        offline = "suara"
        setup().apply { start(); assertTrue(state.value is ModelState.Failed) }
        offline = ""
        setup().apply { open({ false }, { true }); assertEquals(ModelState.Missing, state.value) }
        assertEquals(listOf("id", "suara"), fetched)
        setup().apply { open({ false }, { false }); assertEquals(ModelState.Ready, state.value) }
        assertEquals(listOf("id", "suara", "suara", "en"), fetched)
    }

    @Test
    fun pemasanganLamaTidakDitawari() = runBlocking<Unit> {
        setup().apply { open({ false }, { false }); assertTrue(!ask.value && state.value == ModelState.Ready) }
        assertTrue(fetched.isEmpty())
    }
}
