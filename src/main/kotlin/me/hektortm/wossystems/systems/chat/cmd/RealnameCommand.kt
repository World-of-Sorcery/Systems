package me.hektortm.wossystems.systems.chat.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.systems.chat.NicknameManager
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender

/** `/realname <nickname>`: whose nickname it is. Not registered (plugin.yml lists it without an executor). */
class RealnameCommand(private val nicknameManager: NicknameManager) : CommandExecutor {

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) Utils.error(sender, "nicknames", "error.usage.realname")
        val nick = args.joinToString(" ").replace(" ", "_")
        Bukkit.getLogger().info(nick)
        nicknameManager.getRealNameOrNickname(sender, nick)
        return true
    }
}
