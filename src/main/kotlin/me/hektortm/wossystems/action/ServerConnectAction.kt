package me.hektortm.wossystems.action

import java.util.Locale

/**
 * The `server connect <player|@p> <server>` action line, parsed without
 * a server so it can be tested. The player word is ignored by the handler: it
 * is always the acting player (as with `cooldown`).
 */
@JvmRecord
data class ServerConnectAction(val player: String, val server: String) {

    companion object {
        /** The servers a player can be sent to (the network's server tags). */
        @JvmField
        val SERVERS: List<String> = listOf("hub", "backend", "staging", "live")

        private val WHITESPACE = Regex("\\s+")

        /** Whether the line is a `server …` action (valid or not). */
        @JvmStatic
        fun isServerAction(cmd: String): Boolean {
            val t = cmd.trim { it <= ' ' }
            return t == "server" || t.startsWith("server ")
        }

        /**
         * `server connect <player|@p> <server>` as an action, or null if it
         * is malformed or the server is not one of [SERVERS].
         */
        @JvmStatic
        fun parse(cmd: String): ServerConnectAction? {
            val parts = cmd.trim { it <= ' ' }.split(WHITESPACE).dropLastWhile { it.isEmpty() }
            if (parts.size != 4 || parts[0] != "server" || !parts[1].equals("connect", ignoreCase = true)) return null
            val server = parts[3].lowercase(Locale.ROOT)
            if (!SERVERS.contains(server)) return null
            return ServerConnectAction(parts[2], server)
        }
    }
}
