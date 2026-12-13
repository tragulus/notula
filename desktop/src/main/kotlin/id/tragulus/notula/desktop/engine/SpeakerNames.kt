package id.tragulus.notula.desktop.engine

import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.Speaker

/**
 * Notula 0.3.1: ganti nama pembicara di komputer (sebelumnya hanya bisa di HP). Nama berlaku untuk semua ucapan
 * pembicara itu, ikut ke catatan rapat (penanggung jawab tindak lanjut dan teks yang menyebut nama lama), ekspor,
 * dan sinkron ke HP (isi dokumen berubah, jadi hash sinkron ikut berubah).
 */
object SpeakerNames {
    private val defaultName = Regex("""^(Pembicara|Speaker)\s+\d+$""", RegexOption.IGNORE_CASE)

    /** Label yang tampil sekarang untuk pembicara [id]. */
    fun label(doc: NotulaDocument, id: Int): String =
        doc.speakers.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() } ?: "Pembicara ${id + 1}"

    fun rename(rec: Recording, id: Int, newName: String) {
        val name = newName.trim().replace(Regex("\\s+"), " ")
        rec.update { doc -> apply(doc, id, name) }
        Log.write("pembicara", "rekaman ${rec.id}: pembicara ${id + 1} -> ${name.ifBlank { "(bawaan)" }}")
        Jobs.onChanged(rec)
    }

    fun apply(doc: NotulaDocument, id: Int, name: String): NotulaDocument {
        val oldLabel = label(doc, id)
        val old = doc.speakers.firstOrNull { it.id == id }
        val updated = old?.copy(name = name) ?: Speaker(id, name)
        val speakers = (doc.speakers.filter { it.id != id } + updated).sortedBy { it.id }
        val newLabel = name.ifBlank { "Pembicara ${id + 1}" }
        if (newLabel == oldLabel) return doc.copy(speakers = speakers)
        val re = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(oldLabel) + "(?![\\p{L}\\p{N}])")
        fun fix(s: String) = re.replace(s, Regex.escapeReplacement(newLabel))
        val n = doc.notes
        val notes = n.copy(
            summary = fix(n.summary),
            decisions = n.decisions.map(::fix),
            actionItems = n.actionItems.map { it.copy(text = fix(it.text), owner = fix(it.owner)) },
        )
        return doc.copy(speakers = speakers, notes = notes)
    }

    /** Nama yang pernah diberikan di rekaman lain, terbanyak dipakai dulu (bukan nama bawaan "Pembicara N"). */
    fun used(recordings: List<Recording>, exclude: String? = null): List<String> =
        recordings.asSequence().filter { it.id != exclude }
            .flatMap { r -> r.doc.speakers.asSequence().map { it.name.trim() } }
            .filter { it.isNotBlank() && !defaultName.matches(it) }
            .groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .map { it.key }.toList()
}
