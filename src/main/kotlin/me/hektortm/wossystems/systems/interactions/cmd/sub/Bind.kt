package me.hektortm.wossystems.systems.interactions.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.interactions.BlockChecks
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/interaction bind <id>`: binds the interaction to the block the player looks at. */
class Bind(private val hub: DAOHub) : SubCommand() {

    override val name: String
        get() = "bind"

    override val permission: Permissions
        get() = Permissions.INTER_BIND

    override fun arguments(): List<TabArg> = listOf(TabArg.content("interactions"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (!PermissionUtil.isPlayer(sender)) return
        val p = sender as Player
        if (args.isEmpty()) {
            Utils.info(p, "interactions", "info.usage.bind")
            return
        }

        val interactionId = args[0]
        if (!hub.interactionDAO.interactionExists(interactionId)) {
            // TODO: Re-add Message
            return
        }

        val loc = BlockChecks.getTargetBlock(p)
        if (BlockChecks.isBlockAir(loc.block, p)) return

        if (hub.interactionDAO.bindBlock(interactionId, loc)) {
            Utils.success(p, "interactions", "bind", "%id%", interactionId)
        } else {
            Utils.error(p, "interactions", "error.failed", "%param%", "bind interaction to Block")
        }
    }
}
