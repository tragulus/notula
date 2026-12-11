package com.nousfercorp.triferNoter.glossary

import com.nousfercorp.triferNoter.data.db.AppDatabase
import com.nousfercorp.triferNoter.data.db.Term

/**
 * Notula: kamus istilah. Setiap istilah punya bentuk salah dengar (variants) yang diganti otomatis di transkrip live,
 * hasil impor, dan hasil Rapikan. Istilahnya sendiri juga dipakai untuk merapikan huruf besar-kecil (mis. "brin" →
 * "BRIN"). Pencocokan tidak peka huruf besar dan hanya pada batas kata.
 */
class Glossary private constructor(private val rules: List<Pair<Regex, String>>) {

    fun apply(text: String): String {
        if (rules.isEmpty() || text.isBlank()) return text
        var out = text
        for ((re, term) in rules) out = re.replace(out) { term }
        return out
    }

    val isEmpty: Boolean get() = rules.isEmpty()

    companion object {
        val EMPTY = Glossary(emptyList())

        fun variantsOf(term: Term): List<String> =
            term.variants.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }

        fun from(terms: List<Term>): Glossary {
            val rules = ArrayList<Pair<Regex, String>>()
            for (t in terms) {
                val target = t.term.trim()
                if (target.isEmpty()) continue
                // Bentuk terpanjang dulu agar "sistem informasi" menang atas "sistem".
                val forms = (variantsOf(t) + target).distinctBy { it.lowercase() }.sortedByDescending { it.length }
                for (f in forms) rules += pattern(f) to target
            }
            rules.sortByDescending { it.first.pattern.length }
            return Glossary(rules)
        }

        suspend fun load(db: AppDatabase): Glossary = runCatching { from(db.termDao().getAll()) }.getOrDefault(EMPTY)

        private fun pattern(form: String): Regex {
            val body = form.trim().split(Regex("\\s+")).joinToString("\\s+") { Regex.escape(it) }
            return Regex("(?<![\\p{L}\\p{N}])$body(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        }

        /**
         * Tebak koreksi dari suntingan pengguna: bagian yang berubah (1–4 kata) antara teks lama dan baru.
         * Mengembalikan pasangan (salah dengar, istilah benar) atau null bila suntingannya bukan koreksi istilah.
         */
        fun guessCorrection(before: String, after: String): Pair<String, String>? {
            val a = before.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val b = after.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (a.isEmpty() || b.isEmpty()) return null
            var p = 0
            while (p < a.size && p < b.size && norm(a[p]) == norm(b[p])) p++
            var s = 0
            while (s < a.size - p && s < b.size - p && norm(a[a.size - 1 - s]) == norm(b[b.size - 1 - s])) s++
            val wrong = a.subList(p, a.size - s).joinToString(" ") { strip(it) }.trim()
            val right = b.subList(p, b.size - s).joinToString(" ") { strip(it) }.trim()
            if (wrong.isEmpty() || right.isEmpty()) return null
            if (wrong.split(' ').size > 4 || right.split(' ').size > 4) return null
            if (wrong.equals(right, ignoreCase = false)) return null
            return wrong to right
        }

        private fun strip(w: String) = w.trim { !it.isLetterOrDigit() }
        private fun norm(w: String) = strip(w).lowercase()

        /** Format berkas impor/ekspor: satu istilah per baris, "Istilah = salah1, salah2". Baris "#" diabaikan. */
        fun exportText(terms: List<Term>): String = buildString {
            append("# Kamus istilah Notula. Format: Istilah = salah dengar 1, salah dengar 2\n")
            for (t in terms.sortedBy { it.term.lowercase() }) {
                append(t.term.trim())
                val v = variantsOf(t)
                if (v.isNotEmpty()) append(" = ").append(v.joinToString(", "))
                append('\n')
            }
        }

        fun parseText(text: String): List<Pair<String, List<String>>> =
            text.lines().mapNotNull { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@mapNotNull null
                val idx = line.indexOf('=')
                if (idx < 0) line to emptyList()
                else line.substring(0, idx).trim() to line.substring(idx + 1).split(',').map { it.trim() }.filter { it.isNotEmpty() }
            }.filter { it.first.isNotEmpty() }
    }
}
