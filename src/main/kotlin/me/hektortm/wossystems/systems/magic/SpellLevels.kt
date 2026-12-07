package me.hektortm.wossystems.systems.magic

import me.hektortm.wossystems.systems.magic.model.SpellDef

/**
 * XP and levels of a spell (magic spec §3.5), without the server. A player's progress is
 * their level and the XP gathered towards the next one. XP that crosses several levels
 * runs each level-up in turn; XP at the max level is not kept. A saved level above the
 * spell's max (staff removed rows) stays saved and counts as the max.
 */
object SpellLevels {

    /** The progress after a change, and every level reached on the way (in order). */
    data class Gain(val level: Int, val xp: Double, val reached: List<Int>)

    fun add(level: Int, xp: Double, amount: Double, spell: SpellDef): Gain {
        val max = spell.maxLevel()
        if (level >= max) return Gain(level, 0.0, listOf())
        var lvl = level
        var left = xp + maxOf(0.0, amount)
        val reached = ArrayList<Int>()
        while (lvl < max && left >= spell.xpToNext(lvl)) {
            left -= spell.xpToNext(lvl)
            lvl++
            reached.add(lvl)
        }
        return Gain(lvl, if (lvl >= max) 0.0 else left, reached)
    }

    /** Takes XP towards the next level; never below 0, never a level. */
    fun take(level: Int, xp: Double, amount: Double): Gain = Gain(level, maxOf(0.0, xp - maxOf(0.0, amount)), listOf())

    fun validLevel(level: Int, spell: SpellDef): Boolean = level >= 1 && level <= spell.maxLevel()
}
