package com.nousfercorp.triferNoter.asr

import com.nousfercorp.triferNoter.data.db.Segment

/**
 * Sampai uji.153, peristiwa "replace" TinyASR (seluruh teks sesi, dikirim ulang saat rekaman berhenti) ikut disimpan
 * sebagai segmen, sehingga transkrip rekaman langsung tersimpan dua kali. Di sini salinan itu dicari untuk dihapus.
 */
object LiveReplay {
    /**
     * Segmen yang isinya persis sama dengan gabungan segmen lain di dalam rentang waktunya. Tanda baca dan huruf besar
     * diabaikan (salinannya diformat ulang); suntingan pengguna tidak pernah dianggap salinan.
     */
    fun find(segments: List<Segment>): List<Segment> {
        val left = segments.sortedBy { it.startMs }.toMutableList()
        val out = ArrayList<Segment>()
        for (s in segments.filter { !it.edited && it.text.isNotBlank() }.sortedByDescending { it.text.length }) {
            val inside = left.filter { it.id != s.id && it.startMs >= s.startMs && it.endMs <= s.endMs }
            if (inside.isEmpty() || s.endMs <= s.startMs) continue
            if (letters(inside.joinToString("") { it.text }) != letters(s.text)) continue
            out += s
            left.removeAll { it.id == s.id }
        }
        return out
    }

    private fun letters(text: String) = text.filter { it.isLetterOrDigit() }.lowercase()
}
