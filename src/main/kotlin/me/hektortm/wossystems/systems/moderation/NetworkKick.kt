package me.hektortm.wossystems.systems.moderation

import me.hektortm.wosCore.net.ServerConnect
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Disconnects a player from the whole network. Behind Velocity a normal kick only sends them to the hub, so the proxy
 * is asked to do it (BungeeCord's `KickPlayer` message, like [ServerConnect]'s `Connect`).
 */
object NetworkKick {
    private const val FALLBACK_TICKS = 40L

    fun message(player: String, reason: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use {
            it.writeUTF("KickPlayer")
            it.writeUTF(player)
            it.writeUTF(reason)
        }
        return bytes.toByteArray()
    }

    /**
     * Main thread. `plugin` must have registered [ServerConnect.CHANNEL] (WoSCore has). A player the proxy has not
     * disconnected after two seconds is kicked from this server.
     */
    fun kick(plugin: Plugin, player: Player, text: Component) {
        if (!plugin.server.serverConfig.isProxyEnabled) {
            player.kick(text)
            return
        }
        player.sendPluginMessage(plugin, ServerConnect.CHANNEL, message(player.name, LegacyComponentSerializer.legacySection().serialize(text)))
        plugin.server.scheduler.runTaskLater(plugin, Runnable { if (player.isOnline) player.kick(text) }, FALLBACK_TICKS)
    }
}
