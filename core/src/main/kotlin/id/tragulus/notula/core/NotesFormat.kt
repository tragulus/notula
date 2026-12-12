package id.tragulus.notula.core

/**
 * Notula 0.2.16: susunan catatan rapat yang rapi, dipakai bersama Mac (tampilan, ekspor) dan HP (impor .notula).
 *
 * Penyimpanan tetap memakai [MeetingNotes] agar .notula lama dan baru saling terbaca:
 * - [MeetingNotes.summary] berisi Markdown sederhana: paragraf ringkasan singkat, lalu Pembahasan per topik
 *   ("### Judul topik" diikuti butir "- poin [12:34]").
 * - [MeetingNotes.decisions]: satu keputusan per butir, menit asal sebagai "[12:34]" di akhir teks.
 * - [MeetingNotes.actionItems]: tugas (dengan "[12:34]"), penanggung jawab, [ActionItem.dueText].
 *
 * Model bahasa menjawab dalam JSON berskema ([parseModel]); aplikasi yang menyusunnya jadi bentuk di atas.
 */
object NotesFormat {
    data class Point(val text: String, val atMs: Long? = null)
    data class Topic(val title: String, val points: List<Point>)
    data class Action(val task: String, val owner: String = "", val due: String = "", val atMs: Long? = null)

    /** Isi catatan dalam bentuk terstruktur. */
    data class Draft(
        val brief: String = "",
        val topics: List<Topic> = emptyList(),
        val decisions: List<Point> = emptyList(),
        val actions: List<Action> = emptyList(),
    ) {
        val isEmpty: Boolean get() = brief.isBlank() && topics.isEmpty() && decisions.isEmpty() && actions.isEmpty()
    }

    // ------------------------------------------------------------ menit asal

    /** "[12:34]", "[1:02:03]", atau bentuk lama 0.2.15 "[menit 12]". */
    val citeRegex = Regex("""\s*\[(?:menit\s+(\d+)|(\d{1,2}):(\d{2})(?::(\d{2}))?)]""")

    fun stamp(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }

    fun citeMs(m: MatchResult): Long {
        val g = m.groupValues
        if (g[1].isNotEmpty()) return g[1].toLong() * 60_000
        val a = g[2].toLong()
        val b = g[3].toLong()
        return if (g[4].isNotEmpty()) (a * 3600 + b * 60 + g[4].toLong()) * 1000 else (a * 60 + b) * 1000
    }

    /** "12:34" atau "1:02:03" jadi milidetik; null bila bukan waktu. */
    fun parseTime(s: String?): Long? {
        val m = Regex("""^\s*\[?(\d{1,2}):(\d{2})(?::(\d{2}))?]?\s*$""").find(s ?: return null) ?: return null
        val a = m.groupValues[1].toLong()
        val b = m.groupValues[2].toLong()
        return if (m.groupValues[3].isNotEmpty()) (a * 3600 + b * 60 + m.groupValues[3].toLong()) * 1000 else (a * 60 + b) * 1000
    }

    fun cite(atMs: Long?): String = atMs?.let { " [${stamp(it)}]" } ?: ""

    /** Pisahkan teks dari menit asalnya (menit pertama yang disebut); semua tanda menit dibuang dari teks. */
    fun splitCite(text: String): Point {
        val m = citeRegex.find(text)
        return Point(text.replace(citeRegex, "").trim(), m?.let(::citeMs))
    }

    // ------------------------------------------------------------ ringkasan + pembahasan (Markdown)

    data class Summary(val brief: String, val topics: List<Topic>)

    fun summaryMarkdown(brief: String, topics: List<Topic>): String = buildString {
        if (brief.isNotBlank()) append(brief.trim())
        for (t in topics.filter { it.title.isNotBlank() || it.points.isNotEmpty() }) {
            if (isNotEmpty()) append("\n\n")
            append("### ").append(t.title.trim().ifBlank { "Lain-lain" })
            for (p in t.points) append("\n- ").append(p.text.trim()).append(cite(p.atMs))
        }
    }

    private val headingRe = Regex("""^#{1,6}\s+(.*)$""")
    private val bulletRe = Regex("""^(?:[-*•]|\d+[.)])\s+(.*)$""")

    fun parseSummary(md: String): Summary {
        val brief = ArrayList<String>()
        val topics = ArrayList<Topic>()
        var title: String? = null
        var points = ArrayList<Point>()
        fun flush() {
            title?.let { topics += Topic(it, points) }
            points = ArrayList()
        }
        for (raw in md.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val h = headingRe.find(line)
            val b = bulletRe.find(line)
            when {
                h != null -> { flush(); title = h.groupValues[1].trim().trim('*').trim() }
                title == null && b == null -> brief += line
                title == null -> brief += "• " + b!!.groupValues[1].trim()
                else -> points += splitCite((b?.groupValues?.get(1) ?: line).trim())
            }
        }
        flush()
        return Summary(brief.joinToString("\n"), topics)
    }

    /** Teks polos untuk HP (kolom Pembahasan HP tidak membaca Markdown). */
    fun toPlain(md: String): String {
        val s = parseSummary(md)
        return buildString {
            if (s.brief.isNotBlank()) append(s.brief)
            for (t in s.topics) {
                if (isNotEmpty()) append("\n\n")
                append(t.title)
                for (p in t.points) append("\n• ").append(p.text).append(cite(p.atMs))
            }
        }
    }

    // ------------------------------------------------------------ dari dan ke MeetingNotes

    private val legacyDueRe = Regex("""\s*\(tenggat:\s*([^)]*)\)""", RegexOption.IGNORE_CASE)

    /** Tugas, menit, dan tenggat dari satu tindak lanjut (juga bentuk 0.2.15 "... (tenggat: Jumat) [menit 3]"). */
    fun action(a: ActionItem): Action {
        val legacy = legacyDueRe.find(a.text)
        val p = splitCite(a.text.replace(legacyDueRe, ""))
        return Action(p.text, a.owner.trim(), a.dueText.trim().ifBlank { legacy?.groupValues?.get(1)?.trim().orEmpty() }, p.atMs)
    }

    fun draftOf(n: MeetingNotes): Draft {
        val s = parseSummary(n.summary)
        return Draft(
            brief = s.brief,
            topics = s.topics,
            decisions = n.decisions.filter { it.isNotBlank() }.map(::splitCite),
            actions = n.actionItems.filter { it.text.isNotBlank() }.map(::action),
        )
    }

    fun toNotes(d: Draft, keep: MeetingNotes, language: String = keep.language): MeetingNotes = keep.copy(
        language = language,
        summary = summaryMarkdown(d.brief, d.topics),
        decisions = d.decisions.map { it.text.trim() + cite(it.atMs) },
        actionItems = d.actions.map { a ->
            val old = keep.actionItems.firstOrNull { action(it).task == a.task }
            ActionItem(text = a.task.trim() + cite(a.atMs), owner = a.owner.trim(), dueText = a.due.trim(), done = old?.done ?: false)
        },
    )

    // ------------------------------------------------------------ jawaban model (JSON)

    private val emptyField = setOf("", "-", "—", "tidak ada", "tidak disebut", "tidak jelas", "n/a", "null", "none", "not mentioned", "unclear", "not specified", "unknown")

    private fun field(v: Any?): String {
        val s = (v as? String ?: v?.toString() ?: "").replace("**", "").trim()
        return if (s.lowercase().trimEnd('.') in emptyField) "" else s
    }

    private fun point(v: Any?): Point? = when (v) {
        is String -> splitCite(v).takeIf { field(it.text).isNotEmpty() }
        is Map<*, *> -> {
            val t = field(v["teks"] ?: v["text"] ?: v["isi"])
            if (t.isEmpty()) null else {
                val p = splitCite(t)
                Point(p.text, parseTime(v["waktu"] as? String) ?: p.atMs)
            }
        }
        else -> null
    }

    /** Ambil semua objek JSON tingkat atas dari jawaban (model bisa menulis teks lain atau dua objek). */
    fun jsonObjects(raw: String): List<Map<String, Any?>> {
        val text = raw.replace(Regex("(?s)<think>.*?</think>"), "")
        val out = ArrayList<Map<String, Any?>>()
        var i = 0
        while (i < text.length) {
            val start = text.indexOf('{', i)
            if (start < 0) break
            val stack = ArrayList<Char>()
            var inStr = false
            var esc = false
            var end = -1
            // Titik potong aman terakhir (tepat setelah satu unsur ditutup) bila jawaban terpotong batas token.
            var safeAt = -1
            var safeStack: List<Char> = emptyList()
            for (j in start until text.length) {
                val c = text[j]
                if (inStr) {
                    if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                } else when (c) {
                    '"' -> inStr = true
                    '{', '[' -> stack += c
                    '}', ']' -> {
                        if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
                        if (stack.isEmpty()) { end = j; break }
                        safeAt = j + 1; safeStack = stack.toList()
                    }
                }
            }
            if (end < 0) {
                if (safeAt > 0) {
                    val closers = safeStack.reversed().joinToString("") { if (it == '{') "}" else "]" }
                    runCatching { Json.parse(text.substring(start, safeAt) + closers).asObject() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { out += it }
                }
                break
            }
            runCatching { Json.parse(text.substring(start, end + 1)).asObject() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { out += it }
            i = end + 1
        }
        return out
    }

    /** Jawaban model ke [Draft]; null bila tidak ada JSON yang terbaca. */
    fun parseModel(raw: String): Draft? {
        val objs = jsonObjects(raw).filter { o -> listOf("ringkasan", "topik", "keputusan", "tindak_lanjut").any { it in o } }
        if (objs.isEmpty()) return null
        return merge(objs.map { o ->
            Draft(
                brief = field(o["ringkasan"]),
                topics = o["topik"].asList().mapNotNull { t ->
                    val m = t as? Map<*, *> ?: return@mapNotNull null
                    val title = field(m["judul"] ?: m["title"])
                    val pts = (m["poin"] ?: m["points"]).asList().mapNotNull(::point)
                    if (title.isEmpty() && pts.isEmpty()) null else Topic(title, pts)
                },
                decisions = o["keputusan"].asList().mapNotNull(::point),
                actions = o["tindak_lanjut"].asList().mapNotNull { a ->
                    when (a) {
                        is String -> splitCite(a).takeIf { field(it.text).isNotEmpty() }?.let { Action(it.text, atMs = it.atMs) }
                        is Map<*, *> -> {
                            val t = field(a["tugas"] ?: a["teks"])
                            if (t.isEmpty()) null else {
                                val p = splitCite(t)
                                Action(p.text, field(a["siapa"]), field(a["tenggat"]), parseTime(a["waktu"] as? String) ?: p.atMs)
                            }
                        }
                        else -> null
                    }
                },
            )
        })
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Buang butir kembar (sama setelah dinormalkan, atau kata-katanya hampir sama). */
    fun <T> dedupe(items: List<T>, text: (T) -> String): List<T> {
        val kept = ArrayList<T>()
        val keys = ArrayList<Set<String>>()
        for (it in items) {
            val words = norm(text(it)).split(' ').filter { w -> w.length > 2 }.toSet()
            if (words.isEmpty()) { if (norm(text(it)).isNotEmpty() && kept.none { k -> norm(text(k)) == norm(text(it)) }) kept += it; continue }
            val dup = keys.any { k ->
                val inter = k.intersect(words).size.toFloat()
                val union = k.union(words).size.toFloat()
                union > 0 && inter / union >= 0.8f
            }
            if (!dup) { kept += it; keys += words }
        }
        return kept
    }

    /** Satukan beberapa bagian: topik bernama sama digabung, butir kembar dibuang, urutan dipertahankan. */
    fun merge(parts: List<Draft>): Draft {
        val topics = LinkedHashMap<String, Topic>()
        for (t in parts.flatMap { it.topics }) {
            val k = norm(t.title).ifEmpty { "lain-lain" }
            val prev = topics[k]
            topics[k] = if (prev == null) t else prev.copy(points = prev.points + t.points)
        }
        return Draft(
            brief = parts.map { it.brief }.filter { it.isNotBlank() }.joinToString(" "),
            topics = topics.values.map { it.copy(points = dedupe(it.points) { p -> p.text }) },
            decisions = dedupe(parts.flatMap { it.decisions }) { it.text },
            actions = dedupe(parts.flatMap { it.actions }) { it.task },
        )
    }
}
