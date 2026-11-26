package me.hektortm.wossystems.network

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.net.ServerConnect
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.command.RemoteConsoleCommandSender
import java.util.Locale

/**
 * `wos sendall <server>`: moves every player online on this server to another server of
 * the network through the proxy (Core's [ServerConnect]). Console only (the server
 * console or RCON, which the API's release run uses through the server agent); a player gets
 * the "console only" answer (whatever its permissions, ops included). The node `wos.console`
 * in plugin.yml is granted to nobody; it only hides /wos from players' tab completion.
 */
class WosConsoleCommand : CommandExecutor {

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (!isConsole(sender)) {
            Utils.error(sender, "help", "console-only")
            return true
        }
        val server = sendAllTarget(args)
        if (server == null) {
            sender.sendMessage("Usage: wos sendall <" + SERVERS.joinToString("|") + ">")
            return true
        }
        var sent = 0
        for (p in Bukkit.getOnlinePlayers()) {
            ServerConnect.send(p, server) // console commands run on the main thread
            sent++
        }
        sender.sendMessage("Sent $sent player(s) to $server.")
        return true
    }

    companion object {
        /** The servers players can be sent to (the network's server tags). */
        @JvmField
        val SERVERS: List<String> = listOf("hub", "backend", "staging", "live")

        /** Whether the sender is the console (the server's own or RCON). */
        @JvmStatic
        fun isConsole(sender: CommandSender): Boolean = sender is ConsoleCommandSender || sender is RemoteConsoleCommandSender

        /** The target server of `sendall <server>`, or null when the arguments are wrong. */
        @JvmStatic
        fun sendAllTarget(args: Array<String>): String? {
            if (args.size != 2 || !args[0].equals("sendall", ignoreCase = true)) return null
            val server = args[1].lowercase(Locale.ROOT)
            return if (SERVERS.contains(server)) server else null
        }
    }
}
