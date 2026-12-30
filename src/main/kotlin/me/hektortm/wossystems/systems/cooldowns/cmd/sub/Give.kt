package me.hektortm.wossystems.systems.cooldowns.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.PlayerAndId
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.command.CommandSender
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

class Give(private val hub: DAOHub) : SubCommand() {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    override val name: String
        get() = "give"

    override val permission: Permissions
        get() = Permissions.COOLDOWNS_GIVE

    override fun arguments(): List<TabArg> = listOf(PlayerAndId.first("cooldowns"), TabArg.content("cooldowns"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        val target = PlayerAndId.of(args) { hub.cooldownDAO.getCooldown(it) != null }
        if (target == null) {
            Utils.info(sender, "cooldowns", "info.usage.give")
            return
        }

        val cooldownId = target.id
        if (hub.cooldownDAO.getCooldown(cooldownId) == null) {
            Utils.error(sender, "cooldowns", "error.exists")
            return
        }

        try {
            plugin.cooldownManager.give(target.player, cooldownId)
            Utils.success(sender, "cooldowns", "give", "%player%", target.owner, "%cooldown%", cooldownId)
        } catch (e: Exception) {
            Utils.error(sender, "cooldowns", "error.internal")
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Failed to give cooldown to player: " + target.owner + " with ID: " + cooldownId + e)
        }
    }

    private companion object {
        const val LOG_NAME = "Cooldowns | Give"
    }
}
