package me.hektortm.wossystems.systems.economy.model

import me.hektortm.wossystems.database.BaseEntity
import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

/**
 * Immutable definition of an in-game currency managed by the economy system.
 *
 * Player balances live in the player's session and are accessed via `EconomyDAO`.
 *
 * @param name         the display name
 * @param icon         an optional icon string (e.g. a Unicode symbol or item key)
 * @param color        an optional colour as staff type it ("&6", "§6", "#FFAA00", "&#FFAA00"); see [colorCode]
 * @param isHiddenIfZero when `true`, the currency is omitted from UI if the balance is zero
 * @param isPayable    whether players may /pay it to each other
 * @param maxBalance   the highest balance a player can have; 0 (or less) = no limit
 */
@Table("currencies")
class Currency(
    id: String?,
    @field:Column(notNull = true) val name: String?,
    @field:Column val icon: String?,
    color: String?,
    @field:Column(name = "hidden_if_zero", defaultValue = "FALSE") val isHiddenIfZero: Boolean,
    val isPayable: Boolean,
    maxBalance: Long,
) : BaseEntity(id) {

    constructor(id: String?, name: String?, icon: String?, color: String?, hiddenIfZero: Boolean) :
        this(id, name, icon, color, hiddenIfZero, true, 0)

    /** The colour, ready to put in front of text ("" when the currency has none). */
    @field:Column
    val color: String = colorCode(color)

    /** The highest balance a player can have; 0 = no limit. */
    val maxBalance: Long = maxOf(0, maxBalance)

    /** A balance kept within this currency's limits: never below 0, never above the maximum. */
    fun clamp(balance: Long): Long {
        val floor = maxOf(0, balance)
        return if (maxBalance > 0) minOf(floor, maxBalance) else floor
    }

    companion object {
        private const val CODES = "0123456789abcdefklmnorABCDEFKLMNOR"

        /**
         * A colour as typed in the portal, made ready to put in front of text in a
         * message: "&6" and "&l" become "§6" / "§l", "&#FFAA00" becomes "#FFAA00"
         * (messages understand § codes and #RRGGBB, not &). No colour is "", never
         * null, so it can be concatenated safely.
         */
        @JvmStatic
        fun colorCode(raw: String?): String {
            if (raw == null) return ""
            val c = raw.trim { it <= ' ' }
            val out = StringBuilder(c.length)
            for (i in c.indices) {
                val ch = c[i]
                if (ch == '&' && i + 1 < c.length) {
                    val next = c[i + 1]
                    if (next == '#') continue // "&#RRGGBB": the hex code follows
                    if (CODES.indexOf(next) >= 0) {
                        out.append('§')
                        continue
                    }
                }
                out.append(ch)
            }
            return out.toString()
        }
    }
}
