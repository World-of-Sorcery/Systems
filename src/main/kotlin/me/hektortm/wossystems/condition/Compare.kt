package me.hektortm.wossystems.condition

import java.math.BigDecimal
import java.util.Locale

/**
 * The "Compare values" conditions (`compare_<how>`): the condition's
 * value and its parameter, both with their placeholders filled in, compared
 * with each other. Pure; no server needed.
 *
 * Two numbers are compared as numbers (`10` equals `10.0`).
 * Anything else is compared as text, without colour codes, spaces around it
 * and case (`&aYes` equals `yes`); a text is never greater or
 * less than another.
 */
object Compare {

    private val CODES = Regex("(?i)[§&]([0-9a-fk-or]|#[0-9a-f]{6})")
    private val HEX = Regex("(?i)#[0-9a-f]{6}")

    /** Whether `name` is one of the compare conditions. */
    @JvmStatic
    fun `is`(name: String?): Boolean = name != null && name.lowercase(Locale.ROOT).startsWith("compare_")

    /** The compare condition `name` for `left` and `right`; false for an unknown one. */
    @JvmStatic
    fun test(name: String, left: String?, right: String?): Boolean {
        val how = name.lowercase(Locale.ROOT).substring("compare_".length)
        val a = number(left)
        val b = number(right)
        if (a != null && b != null) {
            val c = a.compareTo(b)
            return when (how) {
                "greater_than" -> c > 0
                "at_least" -> c >= 0
                "less_than" -> c < 0
                "at_most" -> c <= 0
                "equal_to" -> c == 0
                "not_equal_to" -> c != 0
                else -> false
            }
        }
        val same = text(left).equals(text(right), ignoreCase = true)
        return when (how) {
            "equal_to" -> same
            "not_equal_to" -> !same
            else -> false
        }
    }

    /** The number `s` holds, or null. */
    @JvmStatic
    fun number(s: String?): BigDecimal? {
        if (s == null) return null
        val t = s.trim { it <= ' ' }
        if (t.isEmpty()) return null
        return try {
            BigDecimal(t)
        } catch (e: NumberFormatException) {
            null
        }
    }

    private fun text(s: String?): String =
        if (s == null) "" else s.replace(CODES, "").replace(HEX, "").trim { it <= ' ' }
}
