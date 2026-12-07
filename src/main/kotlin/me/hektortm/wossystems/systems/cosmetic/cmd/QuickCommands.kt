package me.hektortm.wossystems.systems.cosmetic.cmd

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.cosmetic.CosmeticManager
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/** `/badges` and `/titles`: open the cosmetic menu on that tab. */
object QuickCommands {

    private val cosmeticManager: CosmeticManager by lazy { JavaPlugin.getPlugin(WoSSystems::class.java).cosmeticManager }

    class BadgeCommand : CommandExecutor {
        override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
            if (PermissionUtil.isPlayer(sender)) return true
            cosmeticManager.open(sender as Player, CosmeticType.BADGE)
            return true
        }
    }

    class TitleCommand : CommandExecutor {
        override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
            if (PermissionUtil.isPlayer(sender)) return true
            cosmeticManager.open(sender as Player, CosmeticType.TITLE)
            return true
        }
    }
}
