package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.refine.RefineChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefineChoiceTest {
    @Test fun `TinyASR tidak ditawarkan untuk transkrip TinyASR`() {
        assertFalse(RefineChoice.available("tinyasr", "tinyasr"))
        assertEquals("medium", RefineChoice.effective("tinyasr", "tinyasr"))
        assertEquals("turbo", RefineChoice.effective("turbo", "tinyasr"))
    }

    @Test fun `TinyASR tetap bisa dipilih untuk transkrip lain`() {
        for (source in listOf(null, "medium", "turbo")) {
            assertTrue(RefineChoice.available("tinyasr", source))
            assertEquals("tinyasr", RefineChoice.effective("tinyasr", source))
        }
    }

    @Test fun `perkiraan waktu memakai ukuran HP bila ada`() {
        val rapat = 108 * 60_000L
        assertEquals(64, RefineChoice.minutes(rapat, RefineChoice.factor("medium", null)!!))
        assertEquals(54, RefineChoice.minutes(rapat, RefineChoice.factor("medium", 0.5f)!!))
        assertNull(RefineChoice.factor("tinyasr", null))
        assertEquals(1, RefineChoice.minutes(5_000, 0.5f))
    }
}
