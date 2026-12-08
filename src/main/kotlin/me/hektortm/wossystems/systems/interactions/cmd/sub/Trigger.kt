package me.hektortm.wossystems.systems.interactions.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.interactions.InteractionManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import java.util.Locale
import org.bukkit.plugin.java.JavaPlugin

/** `/interaction trigger <player> <id>`. */
class Trigger(private val hub: DAOHub) : SubCommand() {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val manager: InteractionManager = plugin.interactionManager

    override val name: String
        get() = "trigger"

    override val permission: Permissions
        get() = Permissions.INTER_TRIGGER

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("interactions"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 2) {
            Utils.info(sender, "interactions", "info.usage.trigger")
            return
        }
        val playerName = args[0]
        val interactionId = args[1].lowercase(Locale.ROOT)
        if (!hub.interactionDAO.interactionExists(interactionId)) {
            // TODO: Re-add Message
            return
        }

        val targetPlayer = Bukkit.getPlayer(playerName)
        if (targetPlayer == null) {
            Utils.error(sender, "general", "error.online")
            return
        }

        manager.triggerInteraction(interactionId, targetPlayer, null)
        Utils.success(sender, "interactions", "trigger", "%id%", interactionId, "%player%", targetPlayer.name)
    }
}
