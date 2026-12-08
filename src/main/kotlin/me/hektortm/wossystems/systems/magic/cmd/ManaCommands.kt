package me.hektortm.wossystems.systems.magic.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.magic.MagicRules
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import me.hektortm.wossystems.systems.magic.cmd.MagicCommand.Companion.answer
import me.hektortm.wossystems.systems.magic.cmd.MagicCommand.Companion.online
import org.bukkit.command.CommandSender
import java.util.Locale

/**
 * `/mana set|give|take <player> <amount>`, `/mana max set|give|take <player> <amount>`.
 * Content runs them as the console, so they answer only a player who typed them, except for errors.
 */
internal class ManaCommands(private val magic: MagicSystem) {

    fun command(): MagicCommand {
        val ops = TabArg.of("set", "give", "take")
        val target = listOf(TabArg.PLAYER, TabArg.NONE)
        return MagicCommand("error.usage.mana")
            .sub("set", Permissions.MANA_SET, target) { s, a -> mana(s, a, "set", false) }
            .sub("give", Permissions.MANA_SET, target) { s, a -> mana(s, a, "give", false) }
            .sub("take", Permissions.MANA_SET, target) { s, a -> mana(s, a, "take", false) }
            .sub("max", Permissions.MANA_SET, listOf(ops, TabArg.PLAYER, TabArg.NONE)) { s, a ->
                if (a.isEmpty()) Utils.info(s, MagicText.FILE, "error.usage.mana")
                else mana(s, a.copyOfRange(1, a.size), a[0].lowercase(Locale.ROOT), true)
            }
            .withHelp("magic_mana")
    }

    /** Sets, raises or lowers the mana (or with [max], the base max) of the player named in `a[0]` by `a[1]`. */
    private fun mana(s: CommandSender, a: Array<String>, op: String, max: Boolean) {
        if (a.size < 2) {
            Utils.info(s, MagicText.FILE, "error.usage.mana")
            return
        }
        val apply: (Double, Double) -> Double = when (op) {
            "set" -> { _, n -> n }
            "give" -> { old, n -> old + n }
            "take" -> { old, n -> old - n }
            else -> {
                Utils.info(s, MagicText.FILE, "error.usage.mana")
                return
            }
        }
        val p = online(s, a[0]) ?: return
        val amount = a[1].toDoubleOrNull() ?: -1.0
        if (amount < 0 || !amount.isFinite()) {
            Utils.error(s, MagicText.FILE, "error.amount", "%amount%", a[1])
            return
        }
        val d = magic.players.data(p) ?: return
        if (max) d.baseMax = apply(d.baseMax, amount) else d.mana = apply(d.mana, amount)
        magic.players.flush(p.uniqueId)
        if (answer(s)) {
            Utils.success(
                s, MagicText.FILE, if (max) "mana.max_set" else "mana.set", "%player%", p.name,
                "%mana%", MagicRules.manaText(d.mana), "%max%", MagicRules.manaText(d.max),
            )
        }
    }
}
