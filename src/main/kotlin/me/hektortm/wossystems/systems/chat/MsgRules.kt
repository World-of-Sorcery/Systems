package me.hektortm.wossystems.systems.chat

import com.google.gson.JsonObject
import me.hektortm.wosCore.presence.NetworkPlayer
import me.hektortm.wosCore.presence.NetworkPresenceRules
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * /msg and /r across servers. A player on this server is messaged directly; anyone else is
 * looked up in the network's online list (wos-api) and the message goes out on [CHANNEL],
 * where the server that has the player shows it ([NetworkMsg]).
 */
object MsgRules {
    /** The bus channel private messages travel on. */
    const val CHANNEL = "wos:msg"

    /** The sender of a message from the console, a command block or content run as the console. */
    const val SERVER_NAME = "Server"

    /** The sender uuid of such a message (the nil uuid, no player's). */
    @JvmField
    val SERVER_UUID = UUID(0L, 0L)

    /** Whether a message came from the server, not a player: it is shown, but nobody can /r to it. */
    @JvmStatic
    fun isServer(sender: UUID?): Boolean = SERVER_UUID == sender

    /** Whom /r answers: the last player someone messaged or got a message from. */
    @JvmRecord
    data class Partner(val uuid: UUID, val name: String)

    /**
     * The player named `name` on another server. Someone the list still has on this server
     * is not here any more (the list lags behind a quit): not found.
     */
    @JvmStatic
    fun findRemote(name: String, selfId: String, online: Collection<NetworkPlayer>): Optional<NetworkPlayer> =
        NetworkPresenceRules.find(name, online).filter { it.server() != selfId }

    /** The message body: `{from, from_name, to, to_name, text}`. */
    @JvmStatic
    fun body(from: UUID, fromName: String, to: UUID, toName: String, text: String): JsonObject {
        val o = JsonObject()
        o.addProperty("from", from.toString())
        o.addProperty("from_name", fromName)
        o.addProperty("to", to.toString())
        o.addProperty("to_name", toName)
        o.addProperty("text", text)
        return o
    }

    /** Each player's last partner. Written on the main thread and the bus thread. */
    class ReplyBook {
        private val partners: MutableMap<UUID, Partner> = ConcurrentHashMap()

        fun remember(player: UUID, partner: UUID, partnerName: String) {
            partners[player] = Partner(partner, partnerName)
        }

        fun partnerOf(player: UUID): Optional<Partner> = Optional.ofNullable(partners[player])

        /** At quit: the entry would only grow the map. */
        fun forget(player: UUID) {
            partners.remove(player)
        }
    }
}
