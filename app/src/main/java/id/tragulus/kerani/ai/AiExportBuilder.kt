package id.tragulus.kerani.ai

import id.tragulus.kerani.asr.Doubts
import id.tragulus.kerani.data.db.Segment
import id.tragulus.kerani.export.TranscriptParagraphs
import id.tragulus.kerani.util.formatClock
import id.tragulus.kerani.util.formatDurationShort
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class AiExportOptions(
    val template: AiTemplate,
    val customPrompt: String = "",
    val withTimestamps: Boolean = false,
    /** Maksimum kata transkrip per bagian; null berarti semua dalam satu bagian. */
    val maxWordsPerPart: Int? = DEFAULT_MAX_WORDS,
) {
    companion object {
        /** ±6.000 kata ≈ 9–12 ribu token Bahasa Indonesia, aman untuk hampir semua chat AI. */
        const val DEFAULT_MAX_WORDS = 6_000
    }
}

data class AiPart(val index: Int, val total: Int, val text: String, val words: Int)

/**
 * Menyusun teks siap-tempel ke chat AI dari transkrip. Transkrip panjang dipecah di batas segmen (tidak pernah di
 * tengah kalimat). Untuk beberapa bagian, bagian awal dan tengah meminta AI menunggu, dan bagian terakhir memuat
 * tugasnya.
 */
object AiExportBuilder {
    private val DATE_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM yyyy, HH.mm", Locale.forLanguageTag("id-ID"))

    /** Isi prompt untuk [template]. Kosong bila [AiTemplate.NONE]. Placeholder {judul} {tanggal} {durasi} diganti. */
    fun promptFor(template: AiTemplate, custom: String, title: String, date: String, duration: String): String =
        AiPrompts.promptFor(template, custom, title, date, duration)

    fun wordCount(segments: List<Segment>): Int = segments.sumOf { countWords(it.text) }

    /** Perkiraan jumlah bagian untuk [options]; berguna untuk pratinjau sebelum menyusun teks. */
    fun estimateParts(segments: List<Segment>, options: AiExportOptions): Int =
        split(usable(segments), options.maxWordsPerPart).size.coerceAtLeast(1)

    fun build(
        title: String,
        createdAtMs: Long,
        durationMs: Long,
        segments: List<Segment>,
        options: AiExportOptions,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<AiPart> {
        val date = DATE_FORMAT.format(Instant.ofEpochMilli(createdAtMs).atZone(zone))
        val duration = formatDurationShort(durationMs)
        val about = "Judul: ${title.trim()}\nTanggal: $date\nDurasi: $duration"
        val prompt = promptFor(options.template, options.customPrompt, title.trim(), date, duration)

        // Teks polos (tanpa perintah) tetap bersih; untuk AI, kata yang meragukan ditandai.
        val clean = usable(segments)
        val marked = if (prompt.isEmpty()) clean else clean.map { it.copy(text = Doubts.annotate(it.text, it.doubts)) }
        val meta = if (marked == clean) about else "$about\n${Doubts.AI_NOTE}"
        val groups = split(marked, options.maxWordsPerPart)
        if (groups.isEmpty()) {
            return listOf(AiPart(1, 1, "$meta\n\n(Tidak ada transkrip.)", 0))
        }
        val n = groups.size

        return groups.mapIndexed { i, group ->
            val idx = i + 1
            val lines = TranscriptParagraphs.merge(group).joinToString("\n") { line(it, options.withTimestamps) }
            val words = group.sumOf { countWords(it.text) }
            val text = when {
                n == 1 -> buildString {
                    if (prompt.isNotEmpty()) append(prompt).append("\n\n")
                    append(meta).append("\n\n")
                    if (prompt.isNotEmpty()) append("--- TRANSKRIP ---\n")
                    append(lines)
                }
                idx == 1 -> buildString {
                    append("Saya akan mengirim satu transkrip panjang dalam $n bagian. ")
                    append("Jangan merangkum atau menjawab dulu. Setelah tiap bagian, balas singkat ")
                    append("\"Bagian X diterima.\" saja. Tugasnya saya berikan setelah bagian terakhir.\n\n")
                    append(meta).append("\n\n")
                    append("--- TRANSKRIP (Bagian $idx dari $n) ---\n").append(lines)
                }
                idx < n -> "Bagian $idx dari $n. Balas hanya \"Bagian $idx diterima.\"\n\n" +
                    "--- TRANSKRIP (Bagian $idx dari $n) ---\n$lines"
                else -> buildString {
                    append("Bagian $idx dari $n (terakhir).\n\n")
                    append("--- TRANSKRIP (Bagian $idx dari $n) ---\n").append(lines).append("\n\n")
                    append("--- SELESAI ---\n")
                    if (prompt.isNotEmpty()) {
                        append("Semua $n bagian transkrip sudah dikirim. Sekarang kerjakan tugas ini berdasarkan SELURUH ")
                        append("transkrip:\n").append(prompt)
                    } else {
                        append("Semua $n bagian transkrip sudah dikirim.")
                    }
                }
            }
            AiPart(idx, n, text, words)
        }
    }

    private fun usable(segments: List<Segment>) = segments.filter { it.text.isNotBlank() }.sortedBy { it.startMs }

    /** Pecah di batas segmen. Satu segmen tidak pernah dibelah. */
    private fun split(segments: List<Segment>, maxWords: Int?): List<List<Segment>> {
        if (segments.isEmpty()) return emptyList()
        if (maxWords == null || maxWords <= 0) return listOf(segments)
        val out = ArrayList<List<Segment>>()
        var cur = ArrayList<Segment>()
        var words = 0
        for (s in segments) {
            val w = countWords(s.text)
            if (cur.isNotEmpty() && words + w > maxWords) {
                out += cur
                cur = ArrayList()
                words = 0
            }
            cur += s
            words += w
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    private fun line(s: Segment, withTimestamps: Boolean): String =
        if (withTimestamps) "[${formatClock(s.startMs)}] ${s.text.trim()}" else s.text.trim()

    private fun countWords(text: String): Int = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
}
