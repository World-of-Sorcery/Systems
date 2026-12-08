package me.hektortm.wossystems.systems.interactions.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.interactions.BlockChecks
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/interaction unbind`: unbinds the block the player looks at. */
class Unbind(private val hub: DAOHub) : SubCommand() {

    override val name: String
        get() = "unbind"

    override val permission: Permissions
        get() = Permissions.INTER_UNBIND

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (!PermissionUtil.isPlayer(sender)) return
        val p = sender as Player

        val loc = BlockChecks.getTargetBlock(p)
        if (BlockChecks.isBlockAir(loc.block, p)) return

        if (hub.interactionDAO.unbindBlock(loc)) {
            Utils.success(sender, "interactions", "unbind")
        } else {
            Utils.error(sender, "interactions", "error.failed", "%param%", "unbind interaction from Block")
        }
    }
}
