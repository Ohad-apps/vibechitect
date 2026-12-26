package com.ohadapps.vibechitect.core

/**
 * Tap-to-type unit parser: accepts how architects write lengths and returns
 * metres. Supported: `3.2m`, `320cm`, `3200mm`, `3200` (bare >= 100 = mm,
 * bare < 100 = m), `10'6"`, `10' 6 1/2"`, `10-6` (feet-inches), `1/2"`,
 * arithmetic with units (`2*450+100`, `3.6m/3`, `(1.2+0.3)m` is not needed —
 * write `1.2m+300mm`), and relative adjustments (`+200`, `-150mm`, `+0.2`)
 * against a current value.
 */
object Units {

    private const val FT = 0.3048
    private const val IN = 0.0254

    /** Parses [input] to metres; [currentM] enables `+200` style relatives. */
    fun parseLengthM(input: String, currentM: Double? = null): Result<Double> {
        val raw = input.trim()
        if (raw.isEmpty()) return Result.failure(IllegalArgumentException("Type a length, e.g. 3.2m"))
        return runCatching {
            // Relative adjustment: leading + or - with a current value.
            if ((raw.startsWith("+") || raw.startsWith("-")) && currentM != null &&
                !raw.drop(1).contains(Regex("[+\\-*/()]"))
            ) {
                val delta = parseAbsolute(raw.drop(1).trim(), bareAsMmThreshold = 10.0)
                val value = if (raw.startsWith("+")) currentM + delta else currentM - delta
                require(value > 0.0) { "Result would be ${fmtLen(value)} — must stay positive" }
                return@runCatching value
            }
            // Feet-inches dash form: 10-6 or 10-6.5 (whole string only).
            Regex("""^(\d+(?:\.\d+)?)-(\d+(?:\.\d+)?)(?:"|in)?$""").matchEntire(raw)?.let { m ->
                return@runCatching m.groupValues[1].toDouble() * FT +
                    m.groupValues[2].toDouble() * IN
            }
            parseAbsolute(raw, bareAsMmThreshold = 100.0)
        }.recoverCatching { e ->
            throw IllegalArgumentException(
                e.message ?: "Could not read \"$input\" — try 3.2m, 320cm, 3200mm or 10'6\""
            )
        }
    }

    private fun parseAbsolute(raw: String, bareAsMmThreshold: Double): Double {
        val tokens = tokenize(raw)
        val parser = Parser(tokens, bareAsMmThreshold)
        val value = parser.parseExpr()
        parser.expectEnd()
        val metres = if (value.isLength) value.v
            else if (kotlin.math.abs(value.v) >= bareAsMmThreshold) value.v * 0.001
            else value.v
        require(metres.isFinite()) { "That is not a finite length" }
        return metres
    }

    /** `3.20 m` style formatting for pills and dimensions. */
    fun fmtLen(m: Double): String =
        String.format(java.util.Locale.US, "%.2f m", m)

    fun fmtLenMm(m: Double): String =
        String.format(java.util.Locale.US, "%.0f mm", m * 1000.0)

    // ------------------------------------------------------------ tokenizer

    private sealed class Tok {
        data class Num(val value: Double) : Tok()
        data class Unit(val factor: Double) : Tok() // to metres
        data class Op(val ch: Char) : Tok()
    }

    private fun tokenize(raw: String): List<Tok> {
        val s = raw.lowercase()
            .replace("′", "'").replace("″", "\"")
            .replace(",", ".")
        val out = mutableListOf<Tok>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || c == '.' -> {
                    var j = i
                    while (j < s.length && (s[j].isDigit() || s[j] == '.')) j++
                    val text = s.substring(i, j)
                    // Fraction: 1/2 (only when directly a numerator/denominator pair)
                    if (j < s.length && s[j] == '/' && text.toDoubleOrNull() != null &&
                        j + 1 < s.length && s[j + 1].isDigit()
                    ) {
                        var k = j + 1
                        while (k < s.length && (s[k].isDigit() || s[k] == '.')) k++
                        val den = s.substring(j + 1, k).toDouble()
                        require(den != 0.0) { "Fraction denominator is zero" }
                        out += Tok.Num(text.toDouble() / den)
                        i = k
                    } else {
                        out += Tok.Num(
                            text.toDoubleOrNull()
                                ?: throw IllegalArgumentException("Bad number \"$text\"")
                        )
                        i = j
                    }
                }
                c == '\'' -> { out += Tok.Unit(FT); i++ }
                c == '"' -> { out += Tok.Unit(IN); i++ }
                c in "+-*/()" -> { out += Tok.Op(c); i++ }
                c.isLetter() -> {
                    var j = i
                    while (j < s.length && s[j].isLetter()) j++
                    when (val word = s.substring(i, j)) {
                        "mm" -> out += Tok.Unit(0.001)
                        "cm" -> out += Tok.Unit(0.01)
                        "m", "metre", "metres", "meter", "meters" -> out += Tok.Unit(1.0)
                        "ft", "foot", "feet" -> out += Tok.Unit(FT)
                        "in", "inch", "inches" -> out += Tok.Unit(IN)
                        else -> throw IllegalArgumentException(
                            "Unknown unit \"$word\" — use m, cm, mm, ft or in"
                        )
                    }
                    i = j
                }
                else -> throw IllegalArgumentException("Unexpected character '$c'")
            }
        }
        return out
    }

    // ------------------------------------------------------------ parser

    /** A value that is either a length in metres or a bare scalar. */
    private data class Value(val v: Double, val isLength: Boolean)

    private class Parser(
        private val tokens: List<Tok>,
        private val bareAsMmThreshold: Double
    ) {
        private var pos = 0
        private fun peek(): Tok? = tokens.getOrNull(pos)
        private fun next(): Tok? = tokens.getOrNull(pos++)

        fun expectEnd() {
            if (pos < tokens.size) throw IllegalArgumentException("Extra text after the length")
        }

        /** Bare scalar next to a length: >= 10 means millimetres, else metres. */
        private fun asLength(value: Value): Double = when {
            value.isLength -> value.v
            kotlin.math.abs(value.v) >= 10.0 -> value.v * 0.001
            else -> value.v
        }

        fun parseExpr(): Value {
            var value = parseTerm()
            while (true) {
                val op = peek() as? Tok.Op ?: break
                if (op.ch != '+' && op.ch != '-') break
                next()
                val rhs = parseTerm()
                value = if (value.isLength || rhs.isLength) {
                    val l = asLength(value); val r = asLength(rhs)
                    Value(if (op.ch == '+') l + r else l - r, isLength = true)
                } else {
                    Value(if (op.ch == '+') value.v + rhs.v else value.v - rhs.v, false)
                }
            }
            return value
        }

        private fun parseTerm(): Value {
            var value = parseFactor()
            while (true) {
                val op = peek() as? Tok.Op ?: break
                if (op.ch != '*' && op.ch != '/') break
                next()
                val rhs = parseFactor()
                value = when {
                    op.ch == '*' && value.isLength && rhs.isLength ->
                        throw IllegalArgumentException("Cannot multiply two lengths")
                    op.ch == '*' -> Value(value.v * rhs.v, value.isLength || rhs.isLength)
                    rhs.v == 0.0 -> throw IllegalArgumentException("Division by zero")
                    value.isLength && rhs.isLength -> Value(value.v / rhs.v, false)
                    else -> Value(value.v / rhs.v, value.isLength)
                }
            }
            return value
        }

        private fun parseFactor(): Value {
            return when (val tok = next()) {
                is Tok.Op -> when (tok.ch) {
                    '(' -> {
                        val v = parseExpr()
                        val close = next()
                        require(close is Tok.Op && close.ch == ')') { "Missing closing )" }
                        v
                    }
                    '-' -> parseFactor().let { Value(-it.v, it.isLength) }
                    '+' -> parseFactor()
                    else -> throw IllegalArgumentException("Unexpected '${tok.ch}'")
                }
                is Tok.Num -> {
                    val unit = peek() as? Tok.Unit
                    if (unit != null) {
                        next()
                        var value = tok.value * unit.factor
                        if (unit.factor == FT) tryParseInches()?.let { value += it }
                        Value(value, isLength = true)
                    } else {
                        Value(tok.value, isLength = false)
                    }
                }
                is Tok.Unit -> throw IllegalArgumentException("Unit without a number")
                null -> throw IllegalArgumentException("Unexpected end of input")
            }
        }

        /** After a feet value: optional whole inches + optional fraction inch. */
        private fun tryParseInches(): Double? {
            val first = peek() as? Tok.Num ?: return null
            val after = tokens.getOrNull(pos + 1)
            if (after is Tok.Unit && after.factor == IN) {
                pos += 2
                return first.value * IN
            }
            if (after is Tok.Num) {
                val after2 = tokens.getOrNull(pos + 2)
                if (after2 is Tok.Unit && after2.factor == IN) {
                    pos += 3
                    return (first.value + after.value) * IN
                }
            }
            return null
        }
    }
}
