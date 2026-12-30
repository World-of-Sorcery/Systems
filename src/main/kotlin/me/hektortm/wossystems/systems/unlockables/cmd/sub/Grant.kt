package me.hektortm.wossystems.systems.unlockables.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.PlayerAndId
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.util.Operations
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/**
 * `/unlockable give|take <player> <id>`: one class for both, they differ only in the
 * operation, its permission and texts. Giving refuses a player who already holds the
 * unlockable, taking one who does not (temp or permanent, by its definition). A `global_`
 * unlockable is the server's and needs no player.
 */
class Grant(private val hub: DAOHub, private val give: Boolean) : SubCommand() {

    override val name: String
        get() = if (give) "give" else "take"

    override val permission: Permissions
        get() = if (give) Permissions.UNLOCKABLE_GIVE else Permissions.UNLOCKABLE_TAKE

    override fun arguments(): List<TabArg> = listOf(PlayerAndId.first("unlockables"), TabArg.content("unlockables"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        val dao = hub.unlockableDAO
        val target = PlayerAndId.of(args, dao::unlockableExists)
        if (target == null || target.rest.isNotEmpty()) {
            Utils.error(sender, "unlockables", "usage.$name")
            return
        }

        val id = target.id
        if (!dao.unlockableExists(id)) {
            Utils.error(sender, "unlockables", "error.not-found")
            return
        }

        val has = dao.holds(target.player, id)
        if (has == give) {
            Utils.info(sender, "unlockables", if (give) "error.has-unlockable" else "error.has-not-unlockable", "%player%", target.owner, "%id%", id)
            return
        }

        dao.modifyUnlockable(target.player?.uniqueId, id, if (give) Operations.GIVE else Operations.TAKE)
        if (sender is Player) {
            Utils.successMsg2Values(sender, "unlockables", name, "%id%", id, "%player%", target.owner)
        }
    }
}
