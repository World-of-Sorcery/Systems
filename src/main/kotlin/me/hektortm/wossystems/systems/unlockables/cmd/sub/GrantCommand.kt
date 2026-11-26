package me.hektortm.wossystems.systems.unlockables.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.util.Operations
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/**
 * `/unlockable give|take <player> <id>`: one class for both, they differ only in the
 * operation, its permission and texts. Giving refuses a player who already holds the
 * unlockable, taking one who does not (temp or permanent, by its definition).
 */
class GrantCommand(private val hub: DAOHub, private val give: Boolean) : SubCommand() {

    override val name: String
        get() = if (give) "give" else "take"

    override val permission: Permissions
        get() = if (give) Permissions.UNLOCKABLE_GIVE else Permissions.UNLOCKABLE_TAKE

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("unlockables"))

    @Suppress("DEPRECATION") // getOfflinePlayer(name), as before
    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.isEmpty() || args.size > 2) {
            Utils.error(sender, "unlockables", "usage.$name")
            return
        }

        val p = Bukkit.getOfflinePlayer(args[0])
        val id = args[1]
        val dao = hub.unlockableDAO

        if (!dao.unlockableExists(id)) {
            Utils.error(sender, "unlockables", "error.not-found")
            return
        }

        val has = if (dao.isTemp(id)) dao.getPlayerTempUnlockable(p, id) else dao.getPlayerUnlockable(p, id)
        if (has == give) {
            Utils.info(sender, "unlockables", if (give) "error.has-unlockable" else "error.has-not-unlockable", "%player%", p.name, "%id%", id)
            return
        }

        dao.modifyUnlockable(p.uniqueId, id, if (give) Operations.GIVE else Operations.TAKE)
        if (sender is Player) {
            Utils.successMsg2Values(sender, "unlockables", name, "%id%", id, "%player%", p.name)
        }
    }
}
