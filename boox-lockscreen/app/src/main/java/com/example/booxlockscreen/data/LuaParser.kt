package com.example.booxlockscreen.data

import java.io.ByteArrayOutputStream

object LuaParser {
    fun parse(source: String): LuaValue.Table = Parser(source).parse()
}

private class Parser(private val source: String) {
    private var pos = 0

    fun parse(): LuaValue.Table {
        skipTrivia()
        consumeReturn()
        skipTrivia()
        if (pos >= source.length || source[pos] != '{') throw IllegalArgumentException("expected a table literal")
        val table = parseTable()
        skipTrivia()
        if (pos != source.length) throw IllegalArgumentException("unexpected content after the table literal")
        return table
    }

    private fun consumeReturn() {
        if (!source.startsWith("return", pos)) return
        val after = pos + "return".length
        if (after < source.length && isIdentifierChar(source[after])) return
        pos = after
    }

    private fun parseTable(): LuaValue.Table {
        pos++
        val entries = ArrayList<Pair<String, LuaValue>>()
        var arrayIndex = 1
        while (true) {
            skipTrivia()
            if (pos >= source.length) throw IllegalArgumentException("unterminated table literal")
            if (source[pos] == '}') { pos++; break }
            when {
                source[pos] == '[' && !isLongBracketStart() -> {
                    val key = parseBracketedKey()
                    skipTrivia()
                    expect('=')
                    entries.add(key to parseValue())
                }
                isValueKeyword() -> {
                    entries.add(arrayIndex.toString() to parseValue())
                    arrayIndex++
                }
                isIdentifierStart(source[pos]) -> {
                    val key = parseIdentifier()
                    skipTrivia()
                    expect('=')
                    entries.add(key to parseValue())
                }
                else -> {
                    entries.add(arrayIndex.toString() to parseValue())
                    arrayIndex++
                }
            }
            skipTrivia()
            when {
                pos >= source.length -> throw IllegalArgumentException("unterminated table literal")
                source[pos] == ',' || source[pos] == ';' -> pos++
                source[pos] == '}' -> { pos++; break }
                else -> throw IllegalArgumentException("expected ',' or '}' in table literal")
            }
        }
        return LuaValue.Table(entries)
    }

    private fun parseBracketedKey(): String {
        pos++
        skipTrivia()
        if (pos >= source.length) throw IllegalArgumentException("unterminated table key")
        val c = source[pos]
        val key = when {
            c == '"' || c == '\'' -> parseQuotedString(c)
            c == '-' || c.isDigit() -> parseInteger()
            else -> throw IllegalArgumentException("invalid table key")
        }
        skipTrivia()
        expect(']')
        return key
    }

    private fun parseInteger(): String {
        val start = pos
        if (source[pos] == '-') pos++
        val digitsStart = pos
        while (pos < source.length && source[pos].isDigit()) pos++
        if (pos == digitsStart) throw IllegalArgumentException("invalid integer key")
        return source.substring(start, pos)
    }

    private fun parseIdentifier(): String {
        val start = pos
        while (pos < source.length && isIdentifierChar(source[pos])) pos++
        return source.substring(start, pos)
    }

    private fun parseValue(): LuaValue {
        skipTrivia()
        if (pos >= source.length) throw IllegalArgumentException("expected a value")
        return when (val c = source[pos]) {
            '{' -> parseTable()
            '"', '\'' -> LuaValue.Str(parseQuotedString(c))
            '[' -> {
                if (isLongBracketStart()) LuaValue.Str(parseLongBracketString())
                else throw IllegalArgumentException("unexpected '[' in value")
            }
            't' -> { consumeKeyword("true"); LuaValue.Bool(true) }
            'f' -> { consumeKeyword("false"); LuaValue.Bool(false) }
            'n' -> { consumeKeyword("nil"); LuaValue.Nil }
            else -> {
                if (c == '-' || c.isDigit()) LuaValue.Num(parseNumber())
                else throw IllegalArgumentException("unexpected character in value")
            }
        }
    }

    private fun consumeKeyword(word: String) {
        if (source.startsWith(word, pos)) pos += word.length
        else throw IllegalArgumentException("malformed literal")
    }

    private fun parseNumber(): Double {
        val start = pos
        if (source[pos] == '-') pos++
        val digitsStart = pos
        while (pos < source.length && source[pos].isDigit()) pos++
        if (pos == digitsStart) throw IllegalArgumentException("invalid number")
        if (pos < source.length && source[pos] == '.') {
            pos++
            val fractionStart = pos
            while (pos < source.length && source[pos].isDigit()) pos++
            if (pos == fractionStart) throw IllegalArgumentException("invalid number")
        }
        if (pos < source.length && (source[pos] == 'e' || source[pos] == 'E')) {
            pos++
            if (pos < source.length && (source[pos] == '+' || source[pos] == '-')) pos++
            val exponentStart = pos
            while (pos < source.length && source[pos].isDigit()) pos++
            if (pos == exponentStart) throw IllegalArgumentException("invalid number")
        }
        return source.substring(start, pos).toDouble()
    }

    private fun parseQuotedString(quote: Char): String {
        pos++
        val bytes = ByteArrayOutputStream()
        while (true) {
            if (pos >= source.length) throw IllegalArgumentException("unterminated string literal")
            val c = source[pos]
            when {
                c == quote -> { pos++; break }
                c == '\\' -> { pos++; decodeEscape(bytes) }
                else -> { bytes.write(c.toString().toByteArray(Charsets.UTF_8)); pos++ }
            }
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    private fun decodeEscape(bytes: ByteArrayOutputStream) {
        if (pos >= source.length) throw IllegalArgumentException("unterminated escape sequence")
        val c = source[pos]
        pos++
        when (c) {
            'n' -> bytes.write(10)
            't' -> bytes.write(9)
            'r' -> bytes.write(13)
            '"' -> bytes.write(34)
            '\'' -> bytes.write(39)
            '\\' -> bytes.write(92)
            '\n' -> bytes.write(10)
            '\r' -> {
                if (pos < source.length && source[pos] == '\n') pos++
                bytes.write(10)
            }
            in '0'..'9' -> {
                var digits = c.toString()
                while (digits.length < 3 && pos < source.length && source[pos] in '0'..'9') {
                    digits += source[pos]
                    pos++
                }
                val value = digits.toInt()
                if (value > 255) throw IllegalArgumentException("decimal escape out of byte range")
                bytes.write(value)
            }
            else -> throw IllegalArgumentException("unsupported escape sequence")
        }
    }

    private fun parseLongBracketString(): String {
        pos++
        var level = 0
        while (pos < source.length && source[pos] == '=') { level++; pos++ }
        if (pos >= source.length || source[pos] != '[') throw IllegalArgumentException("invalid long bracket string")
        pos++
        val contentStart = pos
        while (pos < source.length) {
            if (source[pos] == ']') {
                var j = pos + 1
                var equals = 0
                while (j < source.length && source[j] == '=' && equals < level) { equals++; j++ }
                if (equals == level && j < source.length && source[j] == ']') {
                    val content = source.substring(contentStart, pos)
                    pos = j + 1
                    return content
                }
            }
            pos++
        }
        throw IllegalArgumentException("unterminated long bracket string")
    }

    private fun isLongBracketStart(): Boolean {
        if (pos >= source.length || source[pos] != '[') return false
        var i = pos + 1
        while (i < source.length && source[i] == '=') i++
        return i < source.length && source[i] == '['
    }

    private fun isValueKeyword(): Boolean = isKeyword("true") || isKeyword("false") || isKeyword("nil")

    private fun isKeyword(word: String): Boolean {
        if (!source.startsWith(word, pos)) return false
        val after = pos + word.length
        return after >= source.length || !isIdentifierChar(source[after])
    }

    private fun skipTrivia() {
        while (pos < source.length) {
            val c = source[pos]
            when {
                c == ' ' || c == '\t' || c == '\n' || c == '\r' -> pos++
                c == '-' && pos + 1 < source.length && source[pos + 1] == '-' -> {
                    while (pos < source.length && source[pos] != '\n' && source[pos] != '\r') pos++
                }
                else -> return
            }
        }
    }

    private fun expect(c: Char) {
        if (pos >= source.length || source[pos] != c) throw IllegalArgumentException("expected '$c'")
        pos++
    }
}

private fun isIdentifierStart(c: Char) = c == '_' || c.isLetter()
private fun isIdentifierChar(c: Char) = c == '_' || c.isLetterOrDigit()
