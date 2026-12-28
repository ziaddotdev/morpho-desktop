package app.morpho.core

/**
 * A small JSON reader, enough for ffprobe's -print_format json and the Google
 * Fonts catalogue. The desktop build has no org.json, and pulling a whole
 * serialisation library in for two fixed shapes is not worth it.
 */
sealed interface Json {
    data class Obj(val fields: Map<String, Json>) : Json {
        operator fun get(key: String): Json? = fields[key]
        fun str(key: String): String? = (fields[key] as? Str)?.value
        fun long(key: String): Long? = when (val v = fields[key]) {
            is Num -> v.value.toLong()
            is Str -> v.value.toLongOrNull()
            else -> null
        }
        fun double(key: String): Double? = when (val v = fields[key]) {
            is Num -> v.value
            is Str -> v.value.toDoubleOrNull()
            else -> null
        }
        fun int(key: String): Int? = long(key)?.toInt()
        fun obj(key: String): Obj? = fields[key] as? Obj
        fun arr(key: String): Arr? = fields[key] as? Arr
    }

    data class Arr(val items: List<Json>) : Json {
        val size: Int get() = items.size
        operator fun get(index: Int): Json? = items.getOrNull(index)
        fun obj(index: Int): Obj? = items.getOrNull(index) as? Obj
    }

    data class Str(val value: String) : Json
    data class Num(val value: Double) : Json
    data class Bool(val value: Boolean) : Json
    data object Null : Json

    companion object {
        /** Parses the first JSON value in [text], skipping any leading noise. */
        fun parse(text: String): Json? {
            val start = text.indexOfFirst { it == '{' || it == '[' }
            if (start < 0) return null
            val reader = Reader(text, start)
            return runCatching { reader.value() }.getOrNull()
        }

        private class Reader(val text: String, var index: Int) {
            fun value(): Json {
                skip()
                if (index >= text.length) return Null
                return when (text[index]) {
                    '{' -> obj()
                    '[' -> arr()
                    '"' -> Str(string())
                    't' -> { expect("true"); Bool(true) }
                    'f' -> { expect("false"); Bool(false) }
                    'n' -> { expect("null"); Null }
                    else -> Num(number())
                }
            }

            private fun expect(word: String) {
                require(text.startsWith(word, index)) { "expected $word at $index" }
                index += word.length
            }

            private fun skip() {
                while (index < text.length && text[index].isWhitespace()) index++
            }

            private fun obj(): Obj {
                index++ // {
                val fields = LinkedHashMap<String, Json>()
                skip()
                if (index < text.length && text[index] == '}') { index++; return Obj(fields) }
                while (index < text.length) {
                    skip()
                    val key = string()
                    skip()
                    require(index < text.length && text[index] == ':') { "expected : at $index" }
                    index++
                    fields[key] = value()
                    skip()
                    if (index < text.length && text[index] == ',') { index++; continue }
                    if (index < text.length && text[index] == '}') { index++; return Obj(fields) }
                    error("unterminated object at $index")
                }
                return Obj(fields)
            }

            private fun arr(): Arr {
                index++ // [
                val items = ArrayList<Json>()
                skip()
                if (index < text.length && text[index] == ']') { index++; return Arr(items) }
                while (index < text.length) {
                    items += value()
                    skip()
                    if (index < text.length && text[index] == ',') { index++; continue }
                    if (index < text.length && text[index] == ']') { index++; return Arr(items) }
                    error("unterminated array at $index")
                }
                return Arr(items)
            }

            private fun string(): String {
                require(text[index] == '"') { "expected a string at $index" }
                index++
                val out = StringBuilder()
                while (index < text.length) {
                    when (val c = text[index]) {
                        '"' -> { index++; return out.toString() }
                        '\\' -> {
                            index++
                            when (val escape = text[index]) {
                                'n' -> out.append('\n')
                                't' -> out.append('\t')
                                'r' -> out.append('\r')
                                'b' -> out.append('\b')
                                'f' -> out.append('\u000C')
                                'u' -> {
                                    val hex = text.substring(index + 1, minOf(index + 5, text.length))
                                    out.append(hex.toIntOrNull(16)?.toChar() ?: '?')
                                    index += 4
                                }
                                else -> out.append(escape)
                            }
                            index++
                        }
                        else -> { out.append(c); index++ }
                    }
                }
                return out.toString()
            }

            private fun number(): Double {
                val start = index
                while (index < text.length && (text[index].isDigit() || text[index] in "+-.eE")) index++
                return text.substring(start, index).toDoubleOrNull() ?: 0.0
            }
        }
    }
}
