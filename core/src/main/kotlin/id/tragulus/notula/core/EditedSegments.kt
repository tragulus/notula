package id.tragulus.notula.core

/** Notula 0.3.4: aturan yang sama di HP dan komputer untuk menjaga teks yang sudah dikoreksi pengguna. */
object EditedSegments {
    /**
     * Ganti transkrip [old] dengan hasil baru [fresh]: segmen yang dikoreksi pengguna dipertahankan, dan segmen baru
     * yang tumpang tindih dengannya dibuang.
     */
    fun merge(old: List<TranscriptSegment>, fresh: List<TranscriptSegment>): List<TranscriptSegment> {
        val edited = old.filter { it.edited }
        if (edited.isEmpty()) return fresh
        val kept = fresh.filter { f -> edited.none { e -> f.startMs < e.endMs && f.endMs > e.startMs } }
        return (edited + kept).sortedBy { it.startMs }
    }

    /**
     * Notula versi lama di perangkat lain membuang tanda koreksi. Pasang lagi pada segmen [incoming] yang waktu dan
     * teksnya masih sama dengan segmen terkoreksi di [old].
     */
    fun restoreFlags(old: List<TranscriptSegment>, incoming: List<TranscriptSegment>): List<TranscriptSegment> {
        val edited = old.filter { it.edited }.mapTo(HashSet()) { Triple(it.startMs, it.endMs, it.text.trim()) }
        if (edited.isEmpty()) return incoming
        return incoming.map { if (!it.edited && Triple(it.startMs, it.endMs, it.text.trim()) in edited) it.copy(edited = true) else it }
    }
}
