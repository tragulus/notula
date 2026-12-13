package id.tragulus.notula.desktop.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class NotesLanguageTest {
    @Test
    fun indonesian() = assertEquals("id", NotesLanguage.detectText("Jadi kita sudah sepakat bahwa laporan itu akan dikirim hari Jumat ya, Pak."))

    @Test
    fun english() = assertEquals("en", NotesLanguage.detectText("So we agreed that the report will be sent on Friday, and we should also check the budget with the team."))

    @Test
    fun mixedMostlyIndonesianStaysIndonesian() = assertEquals(
        "id",
        NotesLanguage.detectText("Oke jadi untuk timeline yang kita bahas tadi, deadline-nya itu akhir bulan dan kita harus kirim draft ke donor. The budget is fine."),
    )

    @Test
    fun tooLittleTextDefaultsToIndonesian() = assertEquals("id", NotesLanguage.detectText("OK thanks"))
}
