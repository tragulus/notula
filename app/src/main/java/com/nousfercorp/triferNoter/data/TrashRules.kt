package com.nousfercorp.triferNoter.data

/** Notula 0.3.4: aturan waktu Sampah, sama dengan di komputer. */
object TrashRules {
    const val KEEP_DAYS = 30
    private const val DAY_MS = 24L * 3600 * 1000

    /** Yang dihapus sebelum waktu ini sudah boleh dibuang permanen. */
    fun purgeBefore(now: Long): Long = now - KEEP_DAYS * DAY_MS

    /** Sisa hari, dibulatkan ke atas. */
    fun daysLeft(deletedAt: Long, now: Long): Int =
        ((deletedAt - purgeBefore(now) + DAY_MS - 1) / DAY_MS).toInt().coerceIn(0, KEEP_DAYS)
}
