package me.hektortm.wossystems.systems.economy

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import java.util.OptionalLong

/**
 * Money amounts as players type and read them: "1,250,000" on screen, and
 * "1250000", "1,250,000", "10k", "2.5m", "1b" or "all" when typed.
 */
object Amounts {

    /** 1250000 → "1,250,000". */
    @JvmStatic
    fun format(amount: Long): String = String.format(Locale.US, "%,d", amount)

    /**
     * A typed amount as a whole number, or empty when it isn't one.
     *
     * @param all what "all" / "max" stands for (the player's balance), or a
     *            negative number where "all" makes no sense
     */
    @JvmStatic
    fun parse(typed: String?, all: Long): OptionalLong {
        if (typed == null) return OptionalLong.empty()
        val s = typed.trim { it <= ' ' }.lowercase(Locale.ROOT).replace(",", "").replace("_", "")
        if (s.isEmpty()) return OptionalLong.empty()
        if (s == "all" || s == "max") {
            return if (all >= 0) OptionalLong.of(all) else OptionalLong.empty()
        }

        val unit = when (s[s.length - 1]) {
            'k' -> 1_000L
            'm' -> 1_000_000L
            'b' -> 1_000_000_000L
            else -> 1L
        }
        val number = if (unit == 1L) s else s.substring(0, s.length - 1)
        return try {
            val value = BigDecimal(number).multiply(BigDecimal.valueOf(unit))
            // "2.5k" is 2500; "2.5" (half a coin) is not an amount.
            OptionalLong.of(value.setScale(0, RoundingMode.UNNECESSARY).longValueExact())
        } catch (notAWholeAmount: NumberFormatException) {
            OptionalLong.empty()
        } catch (notAWholeAmount: ArithmeticException) {
            OptionalLong.empty()
        }
    }
}
