package com.nousfercorp.triferNoter.ui.detail

import java.text.Normalizer

/**
 * Pencarian dalam satu rekaman: cocokkan kata/frasa pada teks segmen transkrip.
 *
 * Tidak peka huruf besar-kecil dan diakritik ("cafe" menemukan "café"), frasa multi-kata
 * dicocokkan sebagai frasa dengan spasi yang longgar (spasi ganda/baris baru di transkrip
 * tetap cocok). Rentang hasil menunjuk posisi pada teks ASLI, jadi sorotan di kartu tepat.
 */
object TranscriptSearch {

    /** Satu kemunculan: indeks segmen pada daftar yang dicari + rentang huruf pada teks aslinya. */
    data class Hit(val segmentIndex: Int, val start: Int, val end: Int)

    /**
     * Semua kemunculan [query] pada [texts], urut menurut segmen lalu posisi.
     * Kueri kosong/hanya spasi menghasilkan daftar kosong. Kemunculan tidak tumpang tindih.
     */
    fun find(texts: List<String>, query: String): List<Hit> {
        val needle = normalize(query).text.trim()
        if (needle.isEmpty()) return emptyList()
        val hits = mutableListOf<Hit>()
        texts.forEachIndexed { index, text ->
            val hay = normalize(text)
            var from = 0
            while (true) {
                val at = hay.text.indexOf(needle, from)
                if (at < 0) break
                val start = hay.originalIndex[at]
                val end = hay.originalIndex[at + needle.length - 1] + 1
                hits += Hit(index, start, end)
                from = at + needle.length
            }
        }
        return hits
    }

    private class Normalized(val text: String, val originalIndex: IntArray)

    /**
     * Bentuk ternormalisasi + peta tiap huruf ternormalisasi ke indeks huruf aslinya.
     * Huruf diurai (NFD), tanda diakritik dibuang, huruf dikecilkan, dan deretan spasi
     * diringkas jadi satu spasi (memetakan ke spasi pertama deretan itu).
     */
    private fun normalize(input: String): Normalized {
        val out = StringBuilder(input.length)
        val map = ArrayList<Int>(input.length)
        var pendingSpaceFrom = -1
        input.forEachIndexed { i, ch ->
            if (ch.isWhitespace()) {
                if (out.isNotEmpty() && pendingSpaceFrom < 0) pendingSpaceFrom = i
                return@forEachIndexed
            }
            if (pendingSpaceFrom >= 0) {
                out.append(' ')
                map.add(pendingSpaceFrom)
                pendingSpaceFrom = -1
            }
            val decomposed = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
            for (d in decomposed) {
                if (Character.getType(d) == Character.NON_SPACING_MARK.toInt()) continue
                out.append(d.lowercaseChar())
                map.add(i)
            }
        }
        return Normalized(out.toString(), map.toIntArray())
    }
}
