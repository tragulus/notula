package id.tragulus.kerani

import id.tragulus.kerani.importer.SharedImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedImportTest {
    @Test
    fun audioVideoDanNotulaDiterimaYangLainDitolak() {
        assertTrue(SharedImport.accepts("PTT-20270102.opus", "application/octet-stream"))
        assertTrue(SharedImport.accepts("tanpa nama", "audio/mp4"))
        assertTrue(SharedImport.accepts("Rapat.notula", "application/octet-stream"))
        assertFalse(SharedImport.accepts("laporan.pdf", "application/octet-stream"))
        assertFalse(SharedImport.accepts("arsip", null))
    }

    @Test
    fun namaKirimanTidakBisaKeluarDariFoldernya() {
        assertEquals("a.mp3", SharedImport.safeName("../../databases/a.mp3"))
        assertEquals("", SharedImport.safeName(".."))
        assertEquals("", SharedImport.safeName(null))
        assertEquals("Rapat 2 Jan.m4a", SharedImport.safeName("Rapat 2 Jan.m4a"))
    }
}
