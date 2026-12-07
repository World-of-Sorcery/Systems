package me.hektortm.wossystems.condition

import me.hektortm.wossystems.systems.magic.MagicData
import me.hektortm.wossystems.systems.magic.MagicSystem
import org.bukkit.entity.Player

/**
 * What the magic conditions (spec §9) see of a player. Without magic (switched off, or the
 * player's data not loaded yet) the "has" ones fail.
 *
 * @param magic the magic system, read at each look (it starts after the conditions)
 */
class MagicConditions(private val magic: () -> MagicSystem?) {

    private fun data(player: Player): MagicData? = magic()?.players?.data(player)

    fun knows(player: Player, spellId: String?): Boolean = spellId != null && data(player)?.knows(spellId) == true

    /** The player's level of the spell; 0 when they don't know it. */
    fun level(player: Player, spellId: String?): Int {
        val d = data(player)
        return if (d == null || spellId == null || !d.knows(spellId)) 0 else d.level(spellId)
    }

    fun selected(player: Player): String? = data(player)?.selected

    fun cooldownMs(player: Player, spellId: String?): Long =
        if (spellId == null) 0 else data(player)?.cooldownLeft(spellId, System.currentTimeMillis()) ?: 0

    fun mana(player: Player): Double = data(player)?.mana ?: 0.0

    /** The player has a wand of their own (they may not be carrying it). */
    fun hasWand(player: Player): Boolean = data(player)?.wand != null

    fun holdsWand(player: Player): Boolean = magic()?.wands?.holdsWand(player) == true
}
