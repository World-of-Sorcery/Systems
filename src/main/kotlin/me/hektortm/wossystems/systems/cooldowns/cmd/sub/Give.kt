package me.hektortm.wossystems.systems.cooldowns.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.interactions.InteractionManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

class Give(private val hub: DAOHub) : SubCommand() {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val interManager: InteractionManager = plugin.interactionManager

    override val name: String
        get() = "give"

    override val permission: Permissions
        get() = Permissions.COOLDOWNS_GIVE

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("cooldowns"))

    @Suppress("DEPRECATION") // getOfflinePlayer(name), as before
    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 2) {
            Utils.info(sender, "cooldowns", "info.usage.give")
            return
        }

        val player = Bukkit.getOfflinePlayer(args[0])
        val cooldownId = args[1]

        val cd = hub.cooldownDAO.getCooldown(cooldownId)
        if (cd == null) {
            Utils.error(sender, "cooldowns", "error.exists")
            return
        }

        try {
            hub.cooldownDAO.giveCooldown(player, cooldownId)
        } catch (e: Exception) {
            Utils.error(sender, "cooldowns", "error.internal")
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Failed to give cooldown to player: " + player.name + " with ID: " + cooldownId + e)
        } finally {
            Utils.success(sender, "cooldowns", "give", "%player%", player.name, "%cooldown%", cooldownId)
            val start = cd.start_interaction
            if (start != null) {
                val online = player.player
                if (online != null) interManager.triggerInteraction(start, online, null)
            }
        }
    }

    private companion object {
        const val LOG_NAME = "Cooldowns | Give"
    }
}
