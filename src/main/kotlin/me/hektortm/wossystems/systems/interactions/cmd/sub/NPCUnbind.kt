package me.hektortm.wossystems.systems.interactions.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import net.citizensnpcs.api.CitizensAPI
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/interaction npcunbind`: unbinds the selected Citizens NPC. */
class NPCUnbind(private val hub: DAOHub) : SubCommand() {

    override val name: String
        get() = "npcunbind"

    override val permission: Permissions
        get() = Permissions.INTER_UNBIND

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (!PermissionUtil.isPlayer(sender)) return
        val p = sender as Player
        val npc = CitizensAPI.getDefaultNPCSelector().getSelected(p)

        if (npc == null) {
            Utils.info(p, "interactions", "info.no-npc")
            return
        }
        val npcId = npc.id

        if (hub.interactionDAO.unbindNpc(npcId)) {
            Utils.success(p, "interactions", "npcunbind", "%npc%", npcId.toString())
        } else {
            Utils.error(p, "interactions", "error.failed", "%param%", "unbind interaction from NPC")
        }
    }
}
