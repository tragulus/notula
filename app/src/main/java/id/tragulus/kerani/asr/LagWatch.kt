package id.tragulus.kerani.asr

/**
 * Mencatat apakah teks langsung pernah tertinggal jauh (prosesor HP diperlambat, biasanya saat layar mati), sehingga
 * kalimatnya menggumpal dan perlu dirapikan dari audio. Antrean awal selama mesin dimuat tidak dihitung.
 */
class LagWatch {
    private var caughtUp = false

    @Volatile
    var fellBehind = false
        private set

    fun update(lagMs: Long) {
        if (lagMs <= CAUGHT_UP_MS) caughtUp = true
        if (caughtUp && lagMs >= BEHIND_MS || lagMs >= NEVER_CAUGHT_UP_MS) fellBehind = true
    }

    companion object {
        const val CAUGHT_UP_MS = 500L
        const val BEHIND_MS = 5_000L
        const val NEVER_CAUGHT_UP_MS = 30_000L
    }
}
