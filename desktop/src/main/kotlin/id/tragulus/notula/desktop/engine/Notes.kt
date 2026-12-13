package id.tragulus.notula.desktop.engine

import id.tragulus.notula.desktop.tr
import id.tragulus.notula.core.ActionItem
import id.tragulus.notula.core.MeetingNotes
import id.tragulus.notula.core.NotesFormat
import id.tragulus.notula.core.NotulaDocument
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Notula Mac 0.2.15: catatan rapat (ringkasan, keputusan, tindak lanjut) dibuat di Mac sendiri dari transkrip, tanpa
 * internet setelah model ada.
 *
 * Mesin:
 * - Apple Intelligence (model bahasa Apple di perangkat, lewat pembantu `notula-ai`), bila macOS 26+, Apple Intelligence
 *   menyala, dan bahasa Indonesia didukung model itu.
 * - Cadangan: llama.cpp + Metal (pembantu `notula-llm`) dengan model kecil multibahasa yang diunduh saat pertama dipakai
 *   (Qwen3 4B Instruct atau Gemma 3 4B, Q4_K_M, ±2,5 GB).
 *
 * Transkrip panjang dipotong per bagian; tiap bagian diringkas sendiri (map), lalu ringkasan bagian digabung jadi satu
 * (reduce). Keputusan dan tindak lanjut dari semua bagian disatukan dan yang kembar dibuang. Tiap butir menyebut menit
 * transkrip asalnya. Hasilnya ditandai draf sampai Tuan menyuntingnya.
 *
 * 0.2.16: model menjawab dalam JSON berskema (llama.cpp dipaksa tata bahasa GBNF, Apple memakai skema guided generation),
 * lalu app menyusun catatan rapi: ringkasan singkat, Pembahasan per topik, Keputusan bernomor, dan tabel Tindak lanjut,
 * masing-masing dengan menit asal. Jawaban lama berformat baris tetap terbaca sebagai cadangan.
 * Kedua pembantu berjalan sebagai proses terpisah: bila model macet atau mogok, app tidak ikut tertutup, dan Batal
 * cukup menghentikan proses itu.
 */
object Notes {
    enum class Engine(val id: String, val label: String) {
        AUTO("auto", "Otomatis"),
        APPLE("apple", "Apple Intelligence"),
        QWEN("qwen", "Qwen3 4B"),
        GEMMA("gemma", "Gemma 3 4B"),
        ;

        val model: MacModel? get() = when (this) { QWEN -> MacModel.QWEN; GEMMA -> MacModel.GEMMA; else -> null }

        companion object {
            fun of(id: String) = entries.firstOrNull { it.id == id } ?: AUTO
        }
    }

    data class Item(val minute: Int?, val text: String, val owner: String = "", val due: String = "")
    data class Part(val summary: String, val decisions: List<Item>, val actions: List<Item>)

    class ContextFull : RuntimeException("Bagian transkrip terlalu panjang untuk model")

    /** Huruf kecil, tanpa tanda baca: untuk membuang butir kembar. */
    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    // ---------------------------------------------------------------- pembantu native

    fun helper(name: String): File? = NativeLibs.dir?.let { File(it, Platform.exeName(name)) }?.takeIf { it.isFile }

    @Volatile private var appleCache: String? = null
    /** Status terakhir yang sudah diperiksa (null bila belum); untuk UI tanpa menjalankan proses. */
    val appleStatusCached: String? get() = appleCache

    /** "tersedia", "tersedia-tanpa-id" (Apple Intelligence ada tetapi belum mendukung bahasa Indonesia), atau "tidak: …". */
    fun appleStatus(refresh: Boolean = false): String {
        if (!refresh) appleCache?.let { return it }
        // Notula 0.2.19: Apple Intelligence hanya ada di Mac; di Windows catatan rapat memakai Qwen3 atau Gemma 3.
        if (Platform.isWindows) return "tidak: Apple Intelligence hanya ada di Mac".also { appleCache = it }
        val exe = helper("notula-ai") ?: return "tidak: pembantu Apple Intelligence tidak ada di app ini".also { appleCache = it }
        val s = runCatching {
            val p = ProcessBuilder(exe.path, "status").redirectErrorStream(true).start()
            if (!p.waitFor(15, TimeUnit.SECONDS)) { p.destroyForcibly(); "tidak: pemeriksaan Apple Intelligence tidak menjawab" }
            else p.inputStream.bufferedReader().readText().trim().ifBlank { "tidak: jawaban kosong" }
        }.getOrElse { "tidak: ${it.message}" }
        appleCache = s
        Log.write("catatan", "status Apple Intelligence: $s")
        return s
    }

    fun appleReadable(status: String): String = when {
        status == "tersedia" -> "Tersedia di Mac ini, termasuk bahasa Indonesia."
        status == "tersedia-tanpa-id" -> "Tersedia, tetapi model Apple belum mendukung bahasa Indonesia. Otomatis memakai Qwen3 4B."
        else -> status.removePrefix("tidak: ").replaceFirstChar { it.uppercase() } + "."
    }

    /** Mesin yang benar-benar dipakai untuk pilihan Pengaturan. */
    fun resolve(choice: Engine): Engine = when (choice) {
        Engine.AUTO -> if (appleStatus() == "tersedia") Engine.APPLE else Engine.QWEN
        else -> choice
    }

    @Volatile private var running: Process? = null

    /** Batal: hentikan proses model yang sedang berjalan. */
    fun abort() { running?.destroyForcibly() }

    /**
     * Jalankan satu permintaan ke model. [onTokens] menerima jumlah token yang sudah ditulis (hanya llama.cpp).
     * Mengembalikan null bila dibatalkan.
     */
    private fun generate(
        engine: Engine, system: String, user: String, maxTokens: Int, cancelled: () -> Boolean,
        structured: Boolean = false, onTokens: (Int) -> Unit,
    ): String? {
        val tmp = File(Paths.root, "tmp").apply { mkdirs() }
        val sys = File.createTempFile("sistem", ".txt", tmp).apply { writeText(system) }
        val usr = File.createTempFile("pengguna", ".txt", tmp).apply { writeText(user) }
        val gram = if (structured && engine != Engine.APPLE) File.createTempFile("tata", ".gbnf", tmp).apply { writeText(GRAMMAR) } else null
        try {
            val cmd = when (engine) {
                Engine.APPLE -> listOf(
                    (helper("notula-ai") ?: error("Pembantu Apple Intelligence tidak ada")).path,
                    if (structured) "generate-notes" else "generate", sys.path, usr.path,
                )
                else -> {
                    val m = engine.model!!
                    listOf(
                        (helper("notula-llm") ?: error("Mesin llama.cpp tidak ada di app ini")).path,
                        "-m", m.file().path, "-s", sys.path, "-u", usr.path,
                        "-c", "8192", "-n", maxTokens.toString(), "-t", "0.2",
                    ) + (gram?.let { listOf("-g", it.path) } ?: emptyList())
                }
            }
            val p = ProcessBuilder(cmd).start()
            running = p
            if (cancelled()) p.destroyForcibly()
            val err = StringBuilder()
            val errThread = Thread {
                p.errorStream.bufferedReader().forEachLine { line ->
                    if (line.startsWith("TOKEN ")) line.removePrefix("TOKEN ").trim().toIntOrNull()?.let(onTokens)
                    else synchronized(err) { if (err.length < 4000) err.appendLine(line) }
                }
            }.apply { isDaemon = true; start() }
            val out = p.inputStream.bufferedReader().readText()
            val code = p.waitFor()
            errThread.join(2000)
            running = null
            if (cancelled()) return null
            val errText = synchronized(err) { err.toString() }
            when {
                code == 0 -> return out
                engine != Engine.APPLE && code == 4 -> throw ContextFull()
                engine == Engine.APPLE && errText.contains("context", ignoreCase = true) -> throw ContextFull()
                else -> {
                    Log.write("catatan", "${engine.label} keluar $code: ${errText.lines().filter { it.isNotBlank() }.takeLast(3).joinToString(" / ").take(400)}")
                    error("${engine.label} gagal (kode $code)")
                }
            }
        } finally {
            running = null
            sys.delete(); usr.delete(); gram?.delete()
        }
    }

    // ---------------------------------------------------------------- transkrip dan perintah

    fun stamp(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }

    fun transcriptLines(doc: NotulaDocument): List<String> {
        val names = doc.speakers.associate { it.id to it.name }
        return doc.segments.filter { it.text.isNotBlank() }.map { s ->
            val who = s.speakerId?.let { names[it] }
            "[${stamp(s.startMs)}] " + (if (who != null) "$who: " else "") + s.text.trim()
        }
    }

    fun chunk(lines: List<String>, maxChars: Int): List<List<String>> {
        val out = ArrayList<List<String>>()
        var cur = ArrayList<String>()
        var len = 0
        for (l in lines) {
            if (len + l.length + 1 > maxChars && cur.isNotEmpty()) { out += cur; cur = ArrayList(); len = 0 }
            cur += l; len += l.length + 1
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    /** 0.2.16: jawaban per bagian berupa satu objek JSON; app yang menyusunnya jadi catatan. */
    val SYSTEM_PART = """
        Anda notulis rapat yang teliti. Dari potongan transkrip rapat (bahasa Indonesia, Inggris, atau campuran), susun catatan rapat.
        Jawab HANYA dengan satu objek JSON, tanpa teks lain dan tanpa Markdown, dengan bentuk:
        {"ringkasan": "...", "topik": [{"judul": "...", "poin": [{"teks": "...", "waktu": "mm:ss"}]}],
         "keputusan": [{"teks": "...", "waktu": "mm:ss"}],
         "tindak_lanjut": [{"tugas": "...", "siapa": "...", "tenggat": "...", "waktu": "mm:ss"}]}
        Aturan:
        - ringkasan: 2 sampai 3 kalimat tentang inti bagian rapat ini.
        - topik: 1 sampai 5 pokok bahasan, urut sesuai jalannya rapat. judul singkat (2 sampai 6 kata).
          Tiap topik 1 sampai 5 poin; tiap poin satu kalimat pendek berisi fakta, angka, atau pendapat penting.
        - keputusan: hanya hal yang benar-benar disepakati atau diputuskan. Bila tidak ada, tulis [].
        - tindak_lanjut: tugas yang harus dikerjakan setelah rapat. Bila tidak ada, tulis [].
          siapa: nama atau sebutan orang seperti di transkrip (misalnya Pembicara 2); "" bila tidak jelas.
          tenggat: seperti diucapkan (misalnya "Jumat" atau "akhir Desember"); "" bila tidak disebut.
        - waktu: salin waktu di awal baris transkrip yang menjadi dasar butir itu, misalnya "12:34"; "" bila tidak jelas.
        - Tulis hanya yang benar-benar diucapkan di transkrip. Jangan mengarang nama, tanggal, angka, atau tugas.
        - Pakai bahasa Indonesia yang ringkas dan jelas, juga untuk bagian rapat yang berbahasa Inggris.
    """.trimIndent()

    /** 0.2.16: prompt bagian untuk bahasa catatan [lang] ("id" atau "en"). Kunci JSON tetap sama. */
    fun systemPart(lang: String): String = if (lang != "en") SYSTEM_PART else SYSTEM_PART.replace(
        "- Pakai bahasa Indonesia yang ringkas dan jelas, juga untuk bagian rapat yang berbahasa Inggris.",
        "- Tulis semua isi (nilai JSON) dalam bahasa INGGRIS yang ringkas dan jelas, juga untuk bagian rapat yang berbahasa " +
            "Indonesia. Kunci JSON tetap persis seperti di atas (ringkasan, topik, judul, poin, teks, waktu, keputusan, " +
            "tindak_lanjut, tugas, siapa, tenggat). Write every JSON value in English.",
    )

    /** 0.2.16: prompt penggabung ringkasan untuk bahasa [lang]. */
    fun systemMerge(lang: String): String = if (lang != "en") SYSTEM_MERGE else """
        You are a meeting note-taker. Combine the summaries of the parts of one meeting into one complete summary of 3 to 6
        sentences in English, in the order the meeting went, without adding anything that is not there.
        Answer with one paragraph only, with no title, no list, and no Markdown.
    """.trimIndent()

    /**
     * Tata bahasa GBNF untuk llama.cpp: model hanya bisa menulis JSON berbentuk di atas, jadi jawabannya selalu bisa
     * dibaca app. Diuji dengan pengurai tata bahasa llama.cpp b12939.
     */
    val GRAMMAR = """
        root ::= "{" ws "\"ringkasan\":" ws str "," ws "\"topik\":" ws topiks "," ws "\"keputusan\":" ws poins "," ws "\"tindak_lanjut\":" ws aksis ws "}"
        topiks ::= "[" ws "]" | "[" ws topik ("," ws topik)* ws "]"
        topik ::= "{" ws "\"judul\":" ws str "," ws "\"poin\":" ws poins ws "}"
        poins ::= "[" ws "]" | "[" ws poin ("," ws poin)* ws "]"
        poin ::= "{" ws "\"teks\":" ws str "," ws "\"waktu\":" ws waktu ws "}"
        aksis ::= "[" ws "]" | "[" ws aksi ("," ws aksi)* ws "]"
        aksi ::= "{" ws "\"tugas\":" ws str "," ws "\"siapa\":" ws str "," ws "\"tenggat\":" ws str "," ws "\"waktu\":" ws waktu ws "}"
        waktu ::= "\"" ([0-9]{1,2} ":" [0-9]{2} (":" [0-9]{2})?)? "\""
        str ::= "\"" ( [^"\\\x7F\x00-\x1F] | "\\" (["\\/bfnrt] | "u" [0-9a-fA-F]{4}) )* "\""
        ws ::= [ \t\n]{0,8}
    """.trimIndent()

    fun userPart(title: String, index: Int, total: Int, lines: List<String>): String = buildString {
        appendLine("Judul rekaman: $title")
        if (total > 1) appendLine("Ini bagian ${index + 1} dari $total.")
        appendLine()
        appendLine("Transkrip:")
        lines.forEach { appendLine(it) }
    }

    val SYSTEM_MERGE = """
        Anda notulis rapat. Gabungkan ringkasan bagian-bagian satu rapat menjadi satu ringkasan utuh 3 sampai 6 kalimat
        dalam bahasa Indonesia, urut sesuai jalannya rapat, tanpa menambah hal yang tidak ada.
        Jawab dengan satu paragraf saja, tanpa judul, tanpa daftar, dan tanpa Markdown.
    """.trimIndent()

    // ---------------------------------------------------------------- membaca jawaban model

    private val timeRe = Regex("""\[(\d{1,2}):(\d{2})(?::(\d{2}))?\]""")
    private val headRe = Regex("""^(RINGKASAN|KEPUTUSAN|TINDAK\s+LANJUT|TINDAK)\s*:""", RegexOption.IGNORE_CASE)
    private val bulletRe = Regex("""^\s*(?:[-*•]|\d+[.)])\s*""")
    private val emptyField = setOf("", "-", "—", "tidak ada", "tidak disebut", "tidak jelas", "n/a")

    private fun minuteOf(m: MatchResult): Int {
        val a = m.groupValues[1].toInt()
        val b = m.groupValues[2].toInt()
        return if (m.groupValues[3].isNotEmpty()) a * 60 + b else a
    }

    private fun field(s: String?): String = s?.trim()?.trim('.', ' ')?.takeUnless { it.lowercase() in emptyField } ?: ""

    fun parse(raw: String): Part {
        val text = raw.replace(Regex("(?s)<think>.*?</think>"), "").replace("**", "")
        val summary = StringBuilder()
        val decisions = ArrayList<Item>()
        val actions = ArrayList<Item>()
        var inSummary = false
        for (rawLine in text.lines()) {
            val line = rawLine.replace(bulletRe, "").trim()
            if (line.isEmpty()) { inSummary = false; continue }
            val head = headRe.find(line)
            val key = head?.groupValues?.get(1)?.uppercase()?.replace(Regex("\\s+"), " ")
            val body = if (head != null) line.substring(head.range.last + 1).trim() else ""
            when {
                key == "RINGKASAN" -> { if (summary.isNotEmpty()) summary.append(' '); summary.append(body); inSummary = true }
                key == "KEPUTUSAN" -> {
                    inSummary = false
                    val t = timeRe.find(body)
                    val txt = field(body.replace(timeRe, "")).trim()
                    if (txt.isNotBlank()) decisions += Item(t?.let(::minuteOf), txt)
                }
                key != null -> {
                    inSummary = false
                    val t = timeRe.find(body)
                    val parts = body.replace(timeRe, "").split('|')
                    val txt = field(parts.getOrNull(0))
                    if (txt.isNotBlank()) actions += Item(t?.let(::minuteOf), txt, field(parts.getOrNull(1)), field(parts.getOrNull(2)))
                }
                inSummary -> summary.append(' ').append(line)
            }
        }
        return Part(summary.toString().trim(), decisions, actions)
    }

    /** Buang butir kembar (sama setelah dinormalkan, atau kata-katanya hampir sama). */
    fun dedupe(items: List<Item>): List<Item> {
        val kept = ArrayList<Item>()
        val keys = ArrayList<Set<String>>()
        for (it in items) {
            val words = norm(it.text).split(' ').filter { w -> w.length > 2 }.toSet()
            if (words.isEmpty()) continue
            val dup = keys.any { k ->
                val inter = k.intersect(words).size.toFloat()
                val union = k.union(words).size.toFloat()
                union > 0 && inter / union >= 0.8f
            }
            if (!dup) { kept += it; keys += words }
        }
        return kept
    }

    /** Jawaban model per bagian jadi [NotesFormat.Draft]: JSON (0.2.16) atau, bila tidak ada, format baris lama. */
    fun draftOf(raw: String): NotesFormat.Draft = NotesFormat.parseModel(raw) ?: parse(raw).let { p ->
        NotesFormat.Draft(
            brief = p.summary,
            decisions = p.decisions.map { NotesFormat.Point(it.text, it.minute?.let { m -> m * 60_000L }) },
            actions = p.actions.map { NotesFormat.Action(it.text, it.owner, it.due, it.minute?.let { m -> m * 60_000L }) },
        )
    }

    /** Ringkasan gabungan dari model: buang pikiran, label, dan tanda Markdown. */
    fun cleanMerged(raw: String): String = raw.replace(Regex("(?s)<think>.*?</think>"), "").replace("**", "")
        .lines().map { it.trim().replace(Regex("^(?:#+\\s*)?(?:RINGKASAN|Ringkasan)\\s*:?\\s*"), "") }
        .filter { it.isNotEmpty() }.joinToString(" ").trim()

    // ---------------------------------------------------------------- tanda draf dan sunting

    fun draftFlag(rec: Recording) = File(rec.dir, "catatan-draf")
    fun isDraft(rec: Recording) = draftFlag(rec).exists()

    /** Teks sunting tindak lanjut: "tugas | siapa" per baris. */
    fun actionsToText(items: List<ActionItem>) = items.joinToString("\n") { if (it.owner.isBlank()) it.text else "${it.text} | ${it.owner}" }

    fun actionsFromText(text: String, old: List<ActionItem>): List<ActionItem> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { l ->
        val parts = l.split('|')
        val t = parts[0].trim()
        val owner = parts.getOrNull(1)?.trim().orEmpty()
        val prev = old.firstOrNull { it.text == t }
        ActionItem(text = t, owner = owner, dueEpochMs = prev?.dueEpochMs, done = prev?.done ?: false)
    }

    // ---------------------------------------------------------------- proses utama (dipanggil dari Jobs)

    /**
     * Buat catatan rapat untuk [rec]. [progress] menerima (fase, fraksi). Hasil bagian disimpan per berkas, jadi bila
     * dibatalkan atau Mac mati, bagian yang sudah jadi tidak diulang. Mengembalikan false bila dibatalkan.
     */
    fun run(rec: Recording, ensureModel: (MacModel) -> Boolean, cancelled: () -> Boolean, progress: (String, Float) -> Unit): Boolean {
        val choice = Engine.of(Settings.notesEngine)
        val engine = resolve(choice)
        if (choice == Engine.APPLE && !appleStatus().startsWith("tersedia")) error("Apple Intelligence: ${appleReadable(appleStatus())}")
        return try {
            runWith(rec, engine, ensureModel, cancelled, progress)
        } catch (e: Throwable) {
            // Otomatis: bila model Apple menolak (misalnya pagar pengaman atau bahasa), pakai Qwen3 4B.
            if (choice == Engine.AUTO && engine == Engine.APPLE && e !is InterruptedException) {
                Log.write("catatan", "Apple Intelligence gagal (${e.message}); beralih ke Qwen3 4B")
                runWith(rec, Engine.QWEN, ensureModel, cancelled, progress)
            } else throw e
        }
    }

    private fun runWith(rec: Recording, engine: Engine, ensureModel: (MacModel) -> Boolean, cancelled: () -> Boolean, progress: (String, Float) -> Unit): Boolean {
        engine.model?.let { m -> if (!ensureModel(m)) return false }
        val doc = rec.doc
        val lines = transcriptLines(doc)
        if (lines.isEmpty()) error("Transkrip masih kosong")
        // Model Apple punya konteks ±4.000 token; model llama.cpp dijalankan dengan 8.192 token.
        val maxChars = if (engine == Engine.APPLE) 4_500 else 12_000
        val chunks = chunk(lines, maxChars)
        val lang = if (Settings.notesLanguage == "en") "en" else "id"
        val key = "${engine.id}-j$lang-${Integer.toHexString(lines.hashCode())}-${chunks.size}"
        rec.dir.listFiles().orEmpty().filter { it.name.startsWith("catatan-bagian-") && !it.name.startsWith("catatan-bagian-$key-") }.forEach { it.delete() }
        Log.write("catatan", "mulai: ${engine.label}, ${lines.size} baris, ${chunks.size} bagian (${doc.segments.size} segmen)")
        val t0 = System.currentTimeMillis()
        val parts = ArrayList<NotesFormat.Draft>()
        val steps = chunks.size + (if (chunks.size > 1) 1 else 0)
        for ((i, c) in chunks.withIndex()) {
            if (cancelled()) return false
            val file = File(rec.dir, "catatan-bagian-$key-$i.txt")
            val raw = if (file.exists()) file.readText() else {
                progress(tr("Membaca bagian ${i + 1}/${chunks.size} (${engine.label})", "Reading part ${i + 1}/${chunks.size} (${engine.label})"), i.toFloat() / steps)
                val out = generatePart(engine, doc.meta.title, i, chunks.size, c, cancelled, lang = lang) { tok ->
                    progress(tr("Menulis catatan bagian ${i + 1}/${chunks.size} (${engine.label})", "Writing notes for part ${i + 1}/${chunks.size} (${engine.label})"), (i + (tok / 1000f).coerceAtMost(0.95f)) / steps)
                } ?: return false
                val tmp = File(rec.dir, file.name + ".tmp")
                tmp.writeText(out)
                tmp.renameTo(file)
                out
            }
            parts += draftOf(raw)
        }
        var draft = NotesFormat.merge(parts)
        if (parts.size > 1) {
            if (cancelled()) return false
            progress(tr("Menggabungkan ringkasan (${engine.label})", "Merging the summary (${engine.label})"), chunks.size.toFloat() / steps)
            val user = parts.mapIndexedNotNull { i, p -> p.brief.takeIf { it.isNotBlank() }?.let { "Bagian ${i + 1}: $it" } }.joinToString("\n")
            val merged = runCatching { generate(engine, systemMerge(lang), user, 600, cancelled) {} }
                .onFailure { Log.write("catatan", "gabung ringkasan gagal: ${it.message}; ringkasan bagian dipakai apa adanya") }
                .getOrNull()
            if (merged == null && cancelled()) return false
            merged?.let(::cleanMerged)?.takeIf { it.isNotBlank() }?.let { draft = draft.copy(brief = it) }
        }
        if (draft.isEmpty) error("Model tidak menghasilkan catatan yang bisa dibaca")
        val decisions = draft.decisions
        val actions = draft.actions
        val summary = draft.brief
        rec.update { d -> d.copy(notes = NotesFormat.toNotes(draft, d.notes, lang)) }
        draftFlag(rec).writeText(engine.id)
        rec.dir.listFiles().orEmpty().filter { it.name.startsWith("catatan-bagian-") }.forEach { it.delete() }
        Log.write("catatan", "selesai dalam ${(System.currentTimeMillis() - t0) / 1000} dtk: ${draft.topics.size} topik, ${decisions.size} keputusan, ${actions.size} tindak lanjut, ringkasan ${summary.length} huruf")
        return true
    }

    /** Satu bagian; bila terlalu panjang untuk konteks model, dibagi dua lalu digabung. */
    private fun generatePart(engine: Engine, title: String, i: Int, n: Int, lines: List<String>, cancelled: () -> Boolean, depth: Int = 0, lang: String = "id", onTokens: (Int) -> Unit): String? =
        try {
            generate(engine, systemPart(lang), userPart(title, i, n, lines), 1800, cancelled, structured = true, onTokens = onTokens)
        } catch (e: ContextFull) {
            if (depth >= 2 || lines.size < 2) throw e
            Log.write("catatan", "bagian ${i + 1} terlalu panjang, dibagi dua")
            val half = lines.size / 2
            val a = generatePart(engine, title, i, n, lines.subList(0, half), cancelled, depth + 1, lang, onTokens) ?: return null
            val b = generatePart(engine, title, i, n, lines.subList(half, lines.size), cancelled, depth + 1, lang, onTokens) ?: return null
            a + "\n" + b
        }
}
