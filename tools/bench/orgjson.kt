// Совместимый по API мини-шим org.json для бенчмарка.
// Полноценный stleary/JSON-java недоступен из песочницы (allowlist), на Android
// используется AOSP org.json — ручной парсер того же класса. Числа/строки парсятся честно.
package org.json

class JSONException(message: String) : Exception(message)

internal class Parser(private val s: String) {
    private var i = 0
    private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
    internal fun peek(): Char { ws(); if (i >= s.length) throw JSONException("eof"); return s[i] }
    internal fun next(): Char = peek().also { i++ }

    fun parseValue(): Any? = when (val c = next()) {
        '{' -> parseObject()
        '[' -> parseArray()
        '"' -> { i--; parseString() }
        't' -> { expect("true"); true }
        'f' -> { expect("false"); false }
        'n' -> { expect("null"); null }
        else -> parseNumber(c)
    }

    private fun expect(word: String) {
        if (!s.startsWith(word, i)) throw JSONException("bad literal at $i")
        i += word.length
    }

    internal fun parseObject(): JSONObject {
        val map = LinkedHashMap<String, Any?>()
        if (peek() == '}') { i++; return JSONObject(map) }
        while (true) {
            if (next() != '"') throw JSONException("key expected at $i")
            i-- // вернуться в parseString
            val key = parseString()
            if (next() != ':') throw JSONException("colon expected at $i")
            map[key] = parseValue()
            when (next()) {
                ',' -> continue
                '}' -> return JSONObject(map)
                else -> throw JSONException("bad object at $i")
            }
        }
    }

    private fun parseArray(): JSONArray {
        val list = ArrayList<Any?>()
        if (peek() == ']') { i++; return JSONArray(list) }
        while (true) {
            list.add(parseValue())
            when (next()) {
                ',' -> continue
                ']' -> return JSONArray(list)
                else -> throw JSONException("bad array at $i")
            }
        }
    }

    private fun parseString(): String {
        if (next() != '"') throw JSONException("string expected at $i")
        val sb = StringBuilder()
        while (true) {
            if (i >= s.length) throw JSONException("unterminated string")
            when (val c = s[i++]) {
                '"' -> return sb.toString()
                '\\' -> {
                    when (val e = s[i++]) {
                        '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n')
                        'r' -> sb.append('\r'); 't' -> sb.append('\t')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> throw JSONException("bad escape")
                    }
                }
                else -> sb.append(c)
            }
        }
    }

    private fun parseNumber(first: Char): Any {
        val start = if (first == '-' || first == '+' || first.isDigit()) i - 1 else throw JSONException("bad value at $i")
        while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
        val raw = s.substring(start, i)
        return if (raw.any { it in ".eE" }) raw.toDouble() else raw.toLongOrNull() ?: raw.toDouble()
    }
}

class JSONObject internal constructor(private val map: MutableMap<String, Any?>) {
    constructor() : this(LinkedHashMap())
    constructor(source: String) : this(
        Parser(source).let { p ->
            if (p.peek() != '{') throw JSONException("not an object")
            p.next() // съесть '{'
            p.parseObject().map.toMutableMap()
        },
    )

    fun put(key: String, value: Any?): JSONObject { map[key] = value; return this }
    fun getJSONArray(key: String): JSONArray =
        map[key] as? JSONArray ?: throw JSONException("no JSONArray: $key")
    fun getJSONObject(key: String): JSONObject =
        map[key] as? JSONObject ?: throw JSONException("no JSONObject: $key")
    fun getString(key: String): String =
        map[key] as? String ?: throw JSONException("no String: $key")
    fun optJSONArray(key: String): JSONArray? = map[key] as? JSONArray
    fun optString(key: String): String = map[key] as? String ?: ""
    override fun toString(): String = map.toString()
}

class JSONArray internal constructor(private val list: MutableList<Any?>) {
    constructor() : this(ArrayList())
    fun put(value: Any?): JSONArray { list.add(value); return this }
    fun length(): Int = list.size
    fun getJSONObject(index: Int): JSONObject =
        list[index] as? JSONObject ?: throw JSONException("[$index] not object")
    override fun toString(): String = list.toString()
}
