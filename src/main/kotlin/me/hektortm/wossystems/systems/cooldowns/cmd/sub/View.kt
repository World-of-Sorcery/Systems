package me.hektortm.wossystems.systems.cooldowns.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.PlayerAndId
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.util.Parsers
import org.bukkit.command.CommandSender
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

class View(private val hub: DAOHub) : SubCommand() {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    override val name: String
        get() = "view"

    override val permission: Permissions
        get() = Permissions.COOLDOWNS_VIEW

    override fun arguments(): List<TabArg> = listOf(PlayerAndId.first("cooldowns"), TabArg.content("cooldowns"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        val target = PlayerAndId.of(args) { hub.cooldownDAO.getCooldown(it) != null }
        if (target == null) {
            Utils.info(sender, "cooldowns", "info.usage.view")
            return
        }

        val cooldownId = target.id
        if (hub.cooldownDAO.getCooldown(cooldownId) == null) {
            Utils.error(sender, "cooldowns", "error.exists")
            return
        }

        try {
            val time = hub.cooldownDAO.getRemainingSeconds(target.player, cooldownId)
            when {
                time == null -> Utils.success(sender, "cooldowns", "view.no_cooldown", "%player%", target.owner, "%cooldown%", cooldownId)
                time <= 0 -> Utils.success(sender, "cooldowns", "view.cooldown_expired", "%player%", target.owner, "%cooldown%", cooldownId)
                else -> Utils.success(
                    sender, "cooldowns", "view.active",
                    "%player%", target.owner,
                    "%cooldown%", cooldownId,
                    "%time%", Parsers.formatCooldownTime(time),
                )
            }
        } catch (e: Exception) {
            Utils.error(sender, "cooldowns", "error.internal")
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Failed to view cooldown for player: " + target.owner + " with ID: " + cooldownId + e)
        }
    }

    private companion object {
        const val LOG_NAME = "Cooldowns | View"
    }
}
