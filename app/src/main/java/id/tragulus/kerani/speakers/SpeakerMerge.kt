package id.tragulus.kerani.speakers

import id.tragulus.kerani.data.db.Segment
import id.tragulus.kerani.data.db.SpeakerName

/** Satu baris di daftar pembicara: berapa lama bicaranya dan cuplikan untuk mendengarkan suaranya. */
data class SpeakerRow(val speaker: Int, val talkMs: Long, val sampleStartMs: Long, val sampleEndMs: Long)

/** Keadaan sebelum digabung, untuk tombol Urungkan. */
data class MergeUndo(val target: Int, val labels: Map<Long, Int>, val names: List<SpeakerName>)

object SpeakerMerge {
    private const val SAMPLE_MS = 8_000L

    /** Semua pembicara yang punya baris transkrip, dari yang paling banyak bicara. */
    fun rows(segments: List<Segment>): List<SpeakerRow> =
        segments.filter { it.speaker != null && it.text.isNotBlank() }.groupBy { it.speaker!! }.map { (sp, own) ->
            val longest = own.maxBy { it.endMs - it.startMs }
            SpeakerRow(sp, own.sumOf { it.endMs - it.startMs }, longest.startMs, minOf(longest.endMs, longest.startMs + SAMPLE_MS))
        }.sortedByDescending { it.talkMs }

    /** Label yang dipertahankan: yang sudah diberi nama orang; selebihnya yang paling banyak bicara. */
    fun target(picked: Set<Int>, rows: List<SpeakerRow>, names: List<SpeakerName>): Int? {
        val order = rows.filter { it.speaker in picked }.map { it.speaker }
        val named = names.filter { SpeakerNames.known(listOf(it.name)).isNotEmpty() }.mapTo(HashSet()) { it.speaker }
        return order.firstOrNull { it in named } ?: order.firstOrNull()
    }
}
