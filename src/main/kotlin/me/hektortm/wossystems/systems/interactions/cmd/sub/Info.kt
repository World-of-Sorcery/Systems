package me.hektortm.wossystems.systems.interactions.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.interactions.BlockChecks
import net.citizensnpcs.api.CitizensAPI
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/interaction info npc|block`: which interaction is bound to the selected NPC or the block looked at. */
class Info(private val hub: DAOHub) : SubCommand() {

    override val name: String
        get() = "info"

    override val permission: Permissions
        get() = Permissions.INTER_INFO

    override fun arguments(): List<TabArg> = listOf(TabArg.of("npc", "block"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (!PermissionUtil.isPlayer(sender)) return
        val p = sender as Player

        if (args.isEmpty()) {
            Utils.info(p, "interactions", "info.usage.info")
            return
        }
        val type = args[0]
        if (!type.equals("block", ignoreCase = true) && !type.equals("npc", ignoreCase = true)) {
            Utils.info(p, "interactions", "info.usage.info")
            return
        }
        val npc = CitizensAPI.getDefaultNPCSelector().getSelected(p)
        if (npc == null && type.equals("npc", ignoreCase = true)) {
            Utils.info(p, "interactions", "info.no-npc")
            return
        }
        val loc = BlockChecks.getTargetBlock(p)
        if (type.equals("block", ignoreCase = true) && BlockChecks.isBlockAir(loc.block, p)) return

        var boundId: String? = ""
        when (type) {
            "npc" -> boundId = hub.interactionDAO.getNpcBound(npc!!.id)
            "block" -> boundId = hub.interactionDAO.getBound(loc)
        }

        if (boundId == null || boundId.isEmpty()) {
            Utils.info(p, "interactions", "info.no-bound", "%type%", type)
        } else {
            Utils.success(p, "interactions", "info-output", "%id%", boundId, "%type%", type)
        }
    }
}
