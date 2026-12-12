package id.tragulus.notula.core

/**
 * JSON minimal untuk format .notula: cukup untuk objek/array/string/angka/boolean/null,
 * tanpa dependensi luar agar :core tetap ramping. Bukan parser JSON umum untuk data asing.
 */
internal object Json {
    fun stringify(value: Any?): String = buildString { write(value) }

    private fun StringBuilder.write(value: Any?) {
        when (value) {
            null -> append("null")
            is String -> writeString(value)
            is Boolean, is Number -> append(value.toString())
            is Map<*, *> -> {
                append('{')
                value.entries.forEachIndexed { i, (k, v) ->
                    if (i > 0) append(',')
                    writeString(k.toString()); append(':'); write(v)
                }
                append('}')
            }
            is Iterable<*> -> {
                append('[')
                value.forEachIndexed { i, v -> if (i > 0) append(','); write(v) }
                append(']')
            }
            is FloatArray -> write(value.toList())
            else -> writeString(value.toString())
        }
    }

    private fun StringBuilder.writeString(s: String) {
        append('"')
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }

    fun parse(text: String): Any? {
        val p = Parser(text)
        val v = p.value()
        p.ws()
        require(p.atEnd()) { "JSON tidak valid: sisa teks di posisi ${p.pos}" }
        return v
    }

    private class Parser(private val s: String) {
        var pos = 0
        fun atEnd() = pos >= s.length
        fun ws() { while (pos < s.length && s[pos].isWhitespace()) pos++ }

        fun value(): Any? {
            ws()
            require(pos < s.length) { "JSON kosong" }
            return when (s[pos]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                else -> num()
            }
        }

        private fun expect(word: String) {
            require(s.startsWith(word, pos)) { "JSON tidak valid di posisi $pos" }
            pos += word.length
        }

        private fun obj(): Map<String, Any?> {
            pos++ // {
            val map = LinkedHashMap<String, Any?>()
            ws()
            if (pos < s.length && s[pos] == '}') { pos++; return map }
            while (true) {
                ws(); val key = str(); ws()
                require(pos < s.length && s[pos] == ':') { "JSON: ':' hilang di posisi $pos" }
                pos++
                map[key] = value()
                ws()
                require(pos < s.length) { "JSON terpotong" }
                when (s[pos]) {
                    ',' -> pos++
                    '}' -> { pos++; return map }
                    else -> error("JSON tidak valid di posisi $pos")
                }
            }
        }

        private fun arr(): List<Any?> {
            pos++ // [
            val list = ArrayList<Any?>()
            ws()
            if (pos < s.length && s[pos] == ']') { pos++; return list }
            while (true) {
                list += value()
                ws()
                require(pos < s.length) { "JSON terpotong" }
                when (s[pos]) {
                    ',' -> pos++
                    ']' -> { pos++; return list }
                    else -> error("JSON tidak valid di posisi $pos")
                }
            }
        }

        private fun str(): String {
            require(pos < s.length && s[pos] == '"') { "JSON: string diharapkan di posisi $pos" }
            pos++
            val sb = StringBuilder()
            while (pos < s.length) {
                val c = s[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(pos < s.length) { "JSON terpotong" }
                        when (val e = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                require(pos + 4 <= s.length) { "JSON terpotong" }
                                sb.append(s.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                            else -> error("JSON: escape tidak dikenal \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
            error("JSON terpotong di dalam string")
        }

        private fun num(): Number {
            val start = pos
            while (pos < s.length && s[pos] in "-+0123456789.eE") pos++
            require(pos > start) { "JSON tidak valid di posisi $pos" }
            val raw = s.substring(start, pos)
            return raw.toLongOrNull() ?: raw.toDouble()
        }
    }
}

@Suppress("UNCHECKED_CAST")
internal fun Any?.asObject(): Map<String, Any?> = this as? Map<String, Any?> ?: emptyMap()
internal fun Any?.asList(): List<Any?> = this as? List<Any?> ?: emptyList()
internal fun Any?.asString(): String = this as? String ?: ""
internal fun Any?.asLong(): Long = (this as? Number)?.toLong() ?: 0L
internal fun Any?.asLongOrNull(): Long? = (this as? Number)?.toLong()
internal fun Any?.asDoubleOrNull(): Double? = (this as? Number)?.toDouble()
internal fun Any?.asBoolean(): Boolean = this as? Boolean ?: false
