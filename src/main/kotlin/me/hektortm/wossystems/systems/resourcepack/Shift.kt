package me.hektortm.wossystems.systems.resourcepack

/**
 * Turns a pixel offset into the characters of the pack's shift font:
 * U+F801 + k is -(2^k) px, U+F821 + k is +(2^k) px, k = 0..9.
 */
object Shift {

    private const val NEGATIVE = 0xF801
    private const val POSITIVE = 0xF821
    private const val MAX = 1023

    /** The characters for `px`; "" for 0; null when |px| is above 1023. */
    @JvmStatic
    fun of(px: Int): String? {
        if (px == 0) return ""
        if (px > MAX || px < -MAX) return null
        val base = if (px < 0) NEGATIVE else POSITIVE
        var left = Math.abs(px)
        val out = StringBuilder()
        for (k in 9 downTo 0) {
            val step = 1 shl k
            if (left >= step) {
                out.appendCodePoint(base + k)
                left -= step
            }
        }
        return out.toString()
    }
}
