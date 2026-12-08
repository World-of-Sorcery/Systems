package me.hektortm.wossystems.systems.magic

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.systems.magic.cast.SpellLevelUpEvent
import me.hektortm.wossystems.systems.magic.model.SpellDef
import org.bukkit.Bukkit
import org.bukkit.Sound
import org.bukkit.entity.Player

/**
 * Spell XP and level-ups of online players (magic spec §3.5): casts, hits and kills give
 * XP (CastService), staff change it by command. Each new level runs the spell's level-up
 * actions (or a short message and sound when it has none) and fires
 * [SpellLevelUpEvent]. Progress is saved with the rest of the magic data.
 */
class LevelService internal constructor(private val plugin: WoSSystems, private val players: MagicPlayers) {

    /** Gives XP in a spell the player knows; false when they don't (or are offline). */
    fun giveXp(p: Player, spell: SpellDef, amount: Double): Boolean {
        val d = players.data(p)
        if (d == null || !d.knows(spell.id)) return false
        if (amount <= 0) return true
        val now = d.progress(spell.id)
        val g = SpellLevels.add(now.level, now.xp, amount, spell)
        d.setProgress(spell.id, MagicData.Progress(g.level, g.xp))
        for (level in g.reached) levelUp(p, spell, level)
        return true
    }

    fun takeXp(p: Player, spell: SpellDef, amount: Double): Boolean {
        val d = players.data(p)
        if (d == null || !d.knows(spell.id)) return false
        val now = d.progress(spell.id)
        val g = SpellLevels.take(now.level, now.xp, amount)
        d.setProgress(spell.id, MagicData.Progress(g.level, g.xp))
        return true
    }

    /** Sets the level (XP back to 0); false when not known or outside 1 .. max. A higher level runs its level-up. */
    fun setLevel(p: Player, spell: SpellDef, level: Int): Boolean {
        val d = players.data(p)
        if (d == null || !d.knows(spell.id) || !SpellLevels.validLevel(level, spell)) return false
        val before = minOf(d.level(spell.id), spell.maxLevel())
        d.setProgress(spell.id, MagicData.Progress(level, 0.0))
        for (l in before + 1..level) levelUp(p, spell, l)
        return true
    }

    private fun levelUp(p: Player, spell: SpellDef, level: Int) {
        val actions = spell.levelUpActions()
        if (actions.isEmpty()) {
            Utils.success(p, MagicText.FILE, "level.up", "%spell%", spell.name(), "%level%", level.toString())
            p.playSound(p.location, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.2f)
        } else {
            val lines = actions.map { it.replace("{level}", level.toString()) }
            plugin.actionHandler.executeActions(p, lines, ActionHandler.SourceType.SPELL, spell.id, null)
        }
        Bukkit.getPluginManager().callEvent(SpellLevelUpEvent(p, spell, level))
    }
}
