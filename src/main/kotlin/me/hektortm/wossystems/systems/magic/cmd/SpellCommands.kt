package me.hektortm.wossystems.systems.magic.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.magic.MagicData
import me.hektortm.wossystems.systems.magic.MagicRules
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import me.hektortm.wossystems.systems.magic.cast.CastService
import me.hektortm.wossystems.systems.magic.cmd.MagicCommand.Companion.answer
import me.hektortm.wossystems.systems.magic.cmd.MagicCommand.Companion.online
import me.hektortm.wossystems.systems.magic.cmd.MagicCommand.Companion.spellName
import me.hektortm.wossystems.systems.magic.model.SpellDef
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.util.Locale

/**
 * `/spell learn|forget <player> <id>`, `/spell cast <player> <id> [free]`,
 * `/spell test <id> [level]` (the draft), `/spell list [player]`,
 * `/spell xp give|take <player> <id> <amount>`, `/spell level set <player> <id> <level>`.
 * Content runs them as the console, so they answer only a player who typed them, except for errors.
 */
internal class SpellCommands(private val plugin: Plugin, private val magic: MagicSystem) {

    fun command(): MagicCommand {
        val spells = TabArg.content("spells")
        return MagicCommand("error.usage.spell")
            .sub("learn", Permissions.SPELL_LEARN, listOf(TabArg.PLAYER, spells)) { s, a -> learn(s, a, true) }
            .sub("forget", Permissions.SPELL_LEARN, listOf(TabArg.PLAYER, spells)) { s, a -> learn(s, a, false) }
            .sub("cast", Permissions.SPELL_CAST, listOf(TabArg.PLAYER, spells, TabArg.of("free")), ::cast)
            .sub("test", Permissions.SPELL_TEST, listOf(spells, TabArg.NONE), ::test)
            .sub("list", Permissions.SPELL_LIST, listOf(TabArg.PLAYER), ::list)
            .sub("xp", Permissions.SPELL_PROGRESS, listOf(TabArg.of("give", "take"), TabArg.PLAYER, spells, TabArg.NONE), ::xp)
            .sub("level", Permissions.SPELL_PROGRESS, listOf(TabArg.of("set"), TabArg.PLAYER, spells, TabArg.NONE), ::level)
            .withHelp("magic_spell")
    }

    private fun learn(s: CommandSender, a: Array<String>, learn: Boolean) {
        if (a.size < 2) {
            Utils.info(s, MagicText.FILE, if (learn) "error.usage.learn" else "error.usage.forget")
            return
        }
        val p = online(s, a[0]) ?: return
        val id = a[1]
        if (learn && magic.stores.spell(id) == null) {
            Utils.error(s, MagicText.FILE, "error.unknown_spell", "%id%", id)
            return
        }
        val changed = if (learn) magic.players.learn(p.uniqueId, id) else magic.players.forget(p.uniqueId, id)
        if (!answer(s)) return
        val key = when {
            learn -> if (changed) "learned" else "already_known"
            else -> if (changed) "forgot" else "not_known"
        }
        Utils.success(s, MagicText.FILE, key, "%player%", p.name, "%spell%", spellName(magic, id))
    }

    private fun cast(s: CommandSender, a: Array<String>) {
        if (a.size < 2) {
            Utils.info(s, MagicText.FILE, "error.usage.cast")
            return
        }
        val p = online(s, a[0]) ?: return
        val d = magic.stores.spell(a[1])
        if (d == null) {
            Utils.error(s, MagicText.FILE, "error.unknown_spell", "%id%", a[1])
            return
        }
        val free = a.size > 2 && "free".equals(a[2], ignoreCase = true)
        val r = magic.cast.cast(p, d, if (free) CastService.Mode.FREE else CastService.Mode.CONTENT)
        magic.cast.explain(p, d, r) // the player learns why nothing happened
        if (answer(s) && s !== p && r != CastService.Result.CAST && r != CastService.Result.CHARGING) {
            Utils.error(s, MagicText.FILE, "cast_failed", "%spell%", d.name(), "%result%", r.name.lowercase(Locale.ROOT))
        }
    }

    private fun test(s: CommandSender, a: Array<String>) {
        if (s !is Player) {
            Utils.error(s, MagicText.FILE, "error.players_only")
            return
        }
        if (a.isEmpty()) {
            Utils.info(s, MagicText.FILE, "error.usage.test")
            return
        }
        val id = a[0]
        var level = 0
        if (a.size > 1) {
            level = a[1].toIntOrNull() ?: -1
            if (level < 1) {
                Utils.error(s, MagicText.FILE, "error.level", "%level%", a[1])
                return
            }
        }
        val testLevel = level
        Utils.success(s, MagicText.FILE, "test.loading", "%id%", id)
        Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
            val draft = try {
                magic.stores.fetchDraft(id)
            } catch (e: Exception) {
                null
            }
            Bukkit.getScheduler().runTask(plugin, Runnable { testDraft(s, id, draft, testLevel) })
        })
    }

    /** Casts a fetched draft at [testLevel] (0: level 1) and tells the player how it went. */
    private fun testDraft(p: Player, id: String, draft: SpellDef?, testLevel: Int) {
        if (!p.isOnline) return
        if (draft == null) {
            Utils.error(p, MagicText.FILE, "error.unknown_spell", "%id%", id)
            return
        }
        val r = magic.cast.cast(p, draft, CastService.Mode.TEST, testLevel)
        if (r == CastService.Result.CAST || r == CastService.Result.CHARGING) {
            Utils.success(
                p, MagicText.FILE, "test.cast", "%spell%", draft.name(), "%skipped%", draft.warnings.size.toString(),
                "%level%", draft.at(if (testLevel > 0) testLevel else 1).level.toString(), "%max%", draft.maxLevel().toString(),
            )
        } else {
            magic.cast.explain(p, draft, r)
        }
    }

    private fun list(s: CommandSender, a: Array<String>) {
        val p = if (a.isNotEmpty()) online(s, a[0]) else s as? Player
        if (p == null) {
            if (a.isEmpty()) {
                val all = magic.stores.spells().map { it.name() + " (" + it.id + ")" }
                Utils.success(s, MagicText.FILE, "list.all", "%spells%", if (all.isEmpty()) "-" else all.joinToString(", "))
            }
            return
        }
        val d = magic.players.data(p)
        val names = d?.spells()?.map { spellName(magic, it) } ?: listOf()
        Utils.success(
            s, MagicText.FILE, if (names.isEmpty()) "list.none" else "list.known", "%player%", p.name,
            "%spells%", names.joinToString(", "), "%mana%", if (d == null) "0" else MagicRules.manaText(d.mana),
            "%max%", if (d == null) "0" else MagicRules.manaText(d.max),
        )
    }

    /** `spell xp give|take <player> <spell> <amount>` (spec §3.5). */
    private fun xp(s: CommandSender, a: Array<String>) {
        if (a.size < 4 || !("give".equals(a[0], ignoreCase = true) || "take".equals(a[0], ignoreCase = true))) {
            Utils.info(s, MagicText.FILE, "error.usage.xp")
            return
        }
        val p = online(s, a[1]) ?: return
        val d = knownSpell(s, p, a[2]) ?: return
        val amount = amount(a[3])
        if (amount < 0) {
            Utils.error(s, MagicText.FILE, "error.amount", "%amount%", a[3])
            return
        }
        if ("give".equals(a[0], ignoreCase = true)) magic.levels.giveXp(p, d, amount) else magic.levels.takeXp(p, d, amount)
        progressAnswer(s, p, d)
    }

    /** `spell level set <player> <spell> <level>`: 1 .. the spell's highest level (spec §3.5). */
    private fun level(s: CommandSender, a: Array<String>) {
        if (a.size < 4 || !"set".equals(a[0], ignoreCase = true)) {
            Utils.info(s, MagicText.FILE, "error.usage.level")
            return
        }
        val p = online(s, a[1]) ?: return
        val d = knownSpell(s, p, a[2]) ?: return
        val level = a[3].toIntOrNull() ?: -1
        if (!magic.levels.setLevel(p, d, level)) {
            Utils.error(s, MagicText.FILE, "error.bad_level", "%level%", a[3], "%spell%", d.name(), "%max%", d.maxLevel().toString())
            return
        }
        progressAnswer(s, p, d)
    }

    /** The published spell when the player knows it; else an error and null. */
    private fun knownSpell(s: CommandSender, p: Player, id: String): SpellDef? {
        val d = magic.stores.spell(id)
        if (d == null) {
            Utils.error(s, MagicText.FILE, "error.unknown_spell", "%id%", id)
            return null
        }
        if (magic.players.data(p)?.knows(id) != true) {
            Utils.error(s, MagicText.FILE, "not_known", "%player%", p.name, "%spell%", d.name())
            return null
        }
        return d
    }

    private fun progressAnswer(s: CommandSender, p: Player, d: SpellDef) {
        magic.players.flush(p.uniqueId)
        if (!answer(s)) return
        val pr = magic.players.data(p)?.progress(d.id) ?: MagicData.Progress.START
        Utils.success(
            s, MagicText.FILE, "progress", "%player%", p.name, "%spell%", d.name(),
            "%level%", minOf(pr.level, d.maxLevel()).toString(), "%max%", d.maxLevel().toString(),
            "%xp%", MagicRules.manaText(pr.xp), "%next%", MagicRules.manaText(d.xpToNext(pr.level)),
        )
    }

    private companion object {
        /** A finite number, or -1. */
        fun amount(raw: String): Double = raw.toDoubleOrNull()?.takeIf { it.isFinite() } ?: -1.0
    }
}
