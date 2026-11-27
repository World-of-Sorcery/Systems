package me.hektortm.wossystems.systems.interactions.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import net.citizensnpcs.api.CitizensAPI
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/interaction npcbind <id>`: binds the interaction to the selected Citizens NPC. */
class NPCBind(private val hub: DAOHub) : SubCommand() {

    override val name: String
        get() = "npcbind"

    override val permission: Permissions
        get() = Permissions.INTER_BIND

    override fun arguments(): List<TabArg> = listOf(TabArg.content("interactions"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (!PermissionUtil.isPlayer(sender)) return
        val p = sender as Player
        val npc = CitizensAPI.getDefaultNPCSelector().getSelected(p)

        if (args.isEmpty()) {
            Utils.info(p, "interactions", "info.usage.npcbind")
            return
        }
        if (npc == null) {
            Utils.info(p, "interactions", "info.no-npc")
            return
        }

        val npcId = npc.id
        val interactionId = args[0]
        if (!hub.interactionDAO.interactionExists(interactionId)) {
            // TODO: Re-add Message
            return
        }

        if (hub.interactionDAO.bindNPC(interactionId, npcId)) {
            Utils.success(p, "interactions", "npcbind", "%id%", interactionId, "%npc%", npcId.toString())
        } else {
            Utils.error(p, "interactions", "error.failed", "%param%", "bind interaction to npc")
        }
    }
}
