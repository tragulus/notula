package com.nousfercorp.triferNoter

import com.nousfercorp.triferNoter.data.TrashRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Notula 0.3.4: aturan waktu Sampah. */
class TrashRulesTest {
    private val day = 24L * 3600 * 1000
    private val now = 1_800_000_000_000

    @Test
    fun sisaHari() {
        assertEquals(30, TrashRules.daysLeft(now, now))
        assertEquals(30, TrashRules.daysLeft(now - 1, now))
        assertEquals(1, TrashRules.daysLeft(now - 29 * day - 1, now))
        assertEquals(0, TrashRules.daysLeft(now - 31 * day, now))
    }

    @Test
    fun hanyaYangLewat30HariDibuang() {
        assertTrue(now - 31 * day < TrashRules.purgeBefore(now))
        assertTrue(now - 29 * day > TrashRules.purgeBefore(now))
    }
}
