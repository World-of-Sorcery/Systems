package me.hektortm.wossystems.placeholder

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.ThreadLocalRandom
import java.util.function.DoubleUnaryOperator

/**
 * Sums inside texts: braces that hold a calculation, like
 * `{{stats.amount:a} + {stats.amount:b}}`, become its result once the
 * placeholders inside are filled in (`{5 + 3}` → `8`). Pure; no server needed.
 *
 * A calculation holds numbers, `+ - * / %`, `^` (power), brackets, `pi` and the functions
 * `min`, `max` (two or more values), `round`, `floor`, `ceil`, `abs`, `sqrt`, `sin`, `cos`,
 * `tan` (radians) and `rand()` (0 to 1). It needs at least one operator or function, so
 * `{5}` stays as written. The result shows up to two decimals and none when it is whole
 * (`10 / 4` → `2.5`, `10 / 2` → `5`). Braces that hold anything else (a placeholder nobody
 * knew, the JSON of a `tellraw`, a typo, a division by zero) are left as written.
 *
 * [compile] reads a calculation once with named variables and evaluates it many times (the
 * particle formulas of spells; wos-api checks the same grammar in
 * `internal/spellgraph/formula.go`).
 */
object Maths {

    /** One step of a read calculation: the variables come in as the array the caller passed. */
    private fun interface Node {
        fun at(v: DoubleArray): Double
    }

    /** A calculation read once; [eval] takes the variables' values in the order they were named. */
    fun interface Formula {
        /** @throws IllegalArgumentException on a division or modulo by zero */
        fun eval(vararg vars: Double): Double
    }

    /** `text` with every calculation in braces replaced by its result; inner braces first. */
    @JvmStatic
    fun fill(text: String?): String? {
        if (text == null || text.indexOf('{') < 0) return text
        val out = StringBuilder(text.length)
        val open = ArrayDeque<Int>()
        for (c in text) {
            if (c == '{') {
                open.push(out.length)
                out.append(c)
                continue
            }
            if (c != '}' || open.isEmpty()) {
                out.append(c)
                continue
            }
            val start = open.pop()
            val result = calculate(out.substring(start + 1))
            if (result == null) {
                out.append(c)
            } else {
                out.setLength(start)
                out.append(result)
            }
        }
        return out.toString()
    }

    /** The result of a calculation as text, or null if `expression` isn't one. */
    @JvmStatic
    fun calculate(expression: String): String? {
        if (!looksLikeMaths(expression)) return null
        return try {
            val value = compile(expression).eval()
            if (value.isNaN() || value.isInfinite()) null else format(value)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /**
     * Reads a calculation that may use the named variables (case-insensitive).
     *
     * @throws IllegalArgumentException when it isn't one (a typo, an unknown name)
     */
    @JvmStatic
    fun compile(expression: String, vararg variables: String): Formula {
        val names = variables.map { it.lowercase(Locale.ROOT) }
        val parser = Parser(expression.lowercase(Locale.ROOT), names)
        val node = parser.expression()
        parser.skipSpaces()
        require(parser.done()) { "unexpected text at " + (parser.pos + 1) }
        return Formula { vars -> node.at(vars) }
    }

    /** A number as the calculations show it: up to two decimals, none when whole. */
    @JvmStatic
    fun format(value: Double): String {
        val rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        if (rounded.signum() == 0) return "0"
        return rounded.toPlainString()
    }

    /** Only calculation characters, and at least one operator or function. */
    private fun looksLikeMaths(s: String): Boolean {
        var operator = false
        for (c in s) {
            if ("+-*/%^(".indexOf(c) >= 0) {
                operator = true
            } else if (!(Character.isDigit(c) || c == '.' || c == ',' || c == ')' || c == ' ' || Character.isLetter(c))) {
                return false
            }
        }
        return operator
    }

    /**
     * expression = term (('+' | '-') term)*; term = unary (('*' | '/' | '%') unary)*;
     * unary = ('-' | '+') unary | power; power = primary ('^' unary)?.
     */
    private class Parser(private val s: String, private val vars: List<String>) {
        var pos = 0

        fun done(): Boolean = pos >= s.length

        fun skipSpaces() {
            while (pos < s.length && s[pos] == ' ') pos++
        }

        private fun eat(c: Char): Boolean {
            skipSpaces()
            if (pos < s.length && s[pos] == c) {
                pos++
                return true
            }
            return false
        }

        fun expression(): Node {
            var value = term()
            while (true) {
                val a = value
                value = if (eat('+')) {
                    val b = term()
                    Node { v -> a.at(v) + b.at(v) }
                } else if (eat('-')) {
                    val b = term()
                    Node { v -> a.at(v) - b.at(v) }
                } else {
                    return value
                }
            }
        }

        private fun term(): Node {
            var value = unary()
            while (true) {
                val a = value
                value = if (eat('*')) {
                    val b = unary()
                    Node { v -> a.at(v) * b.at(v) }
                } else if (eat('/')) {
                    val b = unary()
                    Node { v -> divide(a.at(v), b.at(v)) }
                } else if (eat('%')) {
                    val b = unary()
                    Node { v -> modulo(a.at(v), b.at(v)) }
                } else {
                    return value
                }
            }
        }

        private fun unary(): Node {
            if (eat('-')) {
                val a = unary()
                return Node { v -> -a.at(v) }
            }
            if (eat('+')) return unary()
            val base = primary()
            if (!eat('^')) return base
            val exp = unary()
            return Node { v -> Math.pow(base.at(v), exp.at(v)) }
        }

        private fun primary(): Node {
            skipSpaces()
            if (eat('(')) {
                val value = expression()
                require(eat(')')) { "missing )" }
                return value
            }
            if (pos < s.length && Character.isLetter(s[pos])) return name()
            return number()
        }

        private fun number(): Node {
            val start = pos
            while (pos < s.length && (Character.isDigit(s[pos]) || s[pos] == '.')) pos++
            require(start != pos) { "number expected" }
            val n = java.lang.Double.parseDouble(s.substring(start, pos)) // NumberFormatException is an IllegalArgumentException
            return Node { n }
        }

        private fun name(): Node {
            val start = pos
            while (pos < s.length && Character.isLetter(s[pos])) pos++
            val name = s.substring(start, pos)
            if (!eat('(')) {
                val index = vars.indexOf(name)
                if (index >= 0) return Node { v -> v[index] }
                if (name == "pi") return Node { Math.PI }
                throw IllegalArgumentException("( expected after $name")
            }
            val args = ArrayList<Node>()
            if (!eat(')')) {
                args.add(expression())
                while (eat(',')) args.add(expression())
                require(eat(')')) { "missing )" }
            }
            return apply(name, args)
        }

        private companion object {
            fun divide(a: Double, b: Double): Double {
                require(b != 0.0) { "division by zero" }
                return a / b
            }

            fun modulo(a: Double, b: Double): Double {
                require(b != 0.0) { "modulo by zero" }
                return a % b
            }

            fun apply(name: String, args: List<Node>): Node =
                when (name) {
                    "min", "max" -> {
                        require(args.size >= 2) { "$name needs two values" }
                        val min = name == "min"
                        val all = args.toTypedArray()
                        Node { v ->
                            var out = all[0].at(v)
                            for (f in all) out = if (min) Math.min(out, f.at(v)) else Math.max(out, f.at(v))
                            out
                        }
                    }
                    "rand" -> {
                        require(args.isEmpty()) { "rand takes no value" }
                        Node { ThreadLocalRandom.current().nextDouble() }
                    }
                    "round" -> one(name, args) { a -> Math.round(a).toDouble() }
                    "floor" -> one(name, args, Math::floor)
                    "ceil" -> one(name, args, Math::ceil)
                    "abs" -> one(name, args) { a -> Math.abs(a) }
                    "sqrt" -> one(name, args, Math::sqrt)
                    "sin" -> one(name, args, Math::sin)
                    "cos" -> one(name, args, Math::cos)
                    "tan" -> one(name, args, Math::tan)
                    else -> throw IllegalArgumentException("unknown function $name")
                }

            fun one(name: String, args: List<Node>, op: DoubleUnaryOperator): Node {
                require(args.size == 1) { "$name takes one value" }
                val a = args[0]
                return Node { v -> op.applyAsDouble(a.at(v)) }
            }
        }
    }
}
