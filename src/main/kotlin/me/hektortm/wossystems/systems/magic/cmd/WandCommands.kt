package me.hektortm.wossystems.systems.magic.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import me.hektortm.wossystems.systems.magic.cmd.MagicCommand.Companion.answer
import me.hektortm.wossystems.systems.magic.cmd.MagicCommand.Companion.online
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/**
 * `/wand give|restore <player>`, `/wand colour <player> <#RRGGBB|random>`,
 * `/wand skin <player> <skin|default>`, and `/wand` (get it back, pick a skin).
 * Content runs them as the console, so they answer only a player who typed them, except for errors.
 */
internal class WandCommands(private val magic: MagicSystem) {

    fun command(): MagicCommand = MagicCommand("error.usage.wand")
        .bare(::own)
        .sub("give", Permissions.WAND_GIVE, listOf(TabArg.PLAYER)) { s, a -> giveOrRestore(s, a, true) }
        .sub("restore", Permissions.WAND_GIVE, listOf(TabArg.PLAYER)) { s, a -> giveOrRestore(s, a, false) }
        .sub("colour", Permissions.WAND_MANAGE, listOf(TabArg.PLAYER, TabArg.of("random")), ::colour)
        .sub("skin", Permissions.WAND_MANAGE, listOf(TabArg.PLAYER, TabArg.content("wandskins")), ::skin)
        .withHelp("magic_wand")

    /** `/wand`: the player's wand back in the inventory when it isn't there, then the skin menu. */
    private fun own(p: Player) {
        if (magic.players.data(p)?.wand == null) {
            Utils.error(p, MagicText.FILE, "wand.none")
            return
        }
        if (!magic.wands.holdsWand(p) && !hasWand(p)) magic.wands.restore(p)
        magic.wandMenu.open(p)
    }

    private fun colour(s: CommandSender, a: Array<String>) {
        if (a.size < 2) {
            Utils.info(s, MagicText.FILE, "error.usage.wand")
            return
        }
        val p = online(s, a[0]) ?: return
        if (!magic.wands.setColor(p, a[1])) {
            Utils.error(s, MagicText.FILE, "wand.bad_colour", "%colour%", a[1])
            return
        }
        val wand = magic.players.data(p)?.wand
        if (answer(s) && wand != null) Utils.success(s, MagicText.FILE, "wand.colour", "%player%", p.name, "%colour%", wand.color)
    }

    private fun skin(s: CommandSender, a: Array<String>) {
        if (a.size < 2) {
            Utils.info(s, MagicText.FILE, "error.usage.wand")
            return
        }
        val p = online(s, a[0]) ?: return
        val skin = if ("default".equals(a[1], ignoreCase = true)) "" else a[1]
        val k = if (skin.isEmpty()) null else magic.stores.skin(skin)
        if (skin.isNotEmpty() && k == null) {
            Utils.error(s, MagicText.FILE, "wand.unknown_skin", "%skin%", a[1])
            return
        }
        if (k != null && !magic.wands.ownsSkin(p, k)) {
            Utils.error(s, MagicText.FILE, "wand.skin_locked", "%skin%", k.displayName(), "%player%", p.name)
            return
        }
        if (!magic.wands.setSkin(p, skin)) {
            Utils.error(s, MagicText.FILE, "wand.none_for", "%player%", p.name)
            return
        }
        if (answer(s)) Utils.success(s, MagicText.FILE, "wand.skin", "%player%", p.name, "%skin%", k?.displayName() ?: "default")
    }

    private fun hasWand(p: Player): Boolean = p.inventory.contents.any { magic.wands.isOwnWand(it, p) }

    private fun giveOrRestore(s: CommandSender, a: Array<String>, give: Boolean) {
        if (a.isEmpty()) {
            Utils.info(s, MagicText.FILE, "error.usage.wand")
            return
        }
        val p = online(s, a[0]) ?: return
        val ok = if (give) magic.wands.give(p) else magic.wands.restore(p)
        if (!ok) {
            Utils.error(s, MagicText.FILE, if (give) "wand.no_citem" else "wand.none_for", "%player%", p.name)
            return
        }
        if (answer(s)) Utils.success(s, MagicText.FILE, if (give) "wand.given" else "wand.restored", "%player%", p.name)
    }
}
