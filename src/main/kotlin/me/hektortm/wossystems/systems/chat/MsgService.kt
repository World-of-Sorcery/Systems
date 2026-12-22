package me.hektortm.wossystems.systems.chat

import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.net.NetworkBus
import me.hektortm.wosCore.presence.NetworkOnline
import me.hektortm.wosCore.presence.NetworkPlayer
import me.hektortm.wossystems.systems.moderation.filter.PrivateMessage
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.IllegalPluginAccessException
import org.bukkit.plugin.Plugin
import java.time.Instant
import java.util.UUID

/**
 * Sends /msg and /r. A player on this server gets the message directly. Anyone else is looked up
 * in the network's online list (wos-api, off the main thread) and reached through the bus
 * ([MsgRules.CHANNEL], shown by [NetworkMsg] on their server). Without Redis, or when
 * wos-api can't be asked, only players on this server can be messaged.
 *
 * What one player wrote to another is handed to `sent`, for a later /report; it is never filtered.
 */
class MsgService(
    private val plugin: Plugin,
    private val bus: NetworkBus,
    private val online: NetworkOnline?,
    private val selfId: String,
    private val lang: LangManager,
    private val mutedNotice: (Player) -> Component?,
    private val sent: (PrivateMessage) -> Unit,
) : Listener {

    private val book = MsgRules.ReplyBook()

    fun book(): MsgRules.ReplyBook = book

    /** Main thread: `from` messages the player named `targetName`, wherever they are. A muted player only gets the notice. */
    fun send(from: Player, targetName: String, text: String) {
        mutedNotice(from)?.let {
            from.sendMessage(it)
            return
        }
        send(from, from.uniqueId, from.name, targetName, text)
    }

    /**
     * Main thread: the console, a command block or content run as the console messages a player, as
     * [MsgRules.SERVER_NAME]. Nobody can /r to it ([MsgRules.isServer]).
     */
    fun sendFromServer(from: CommandSender, targetName: String, text: String) {
        send(from, MsgRules.SERVER_UUID, MsgRules.SERVER_NAME, targetName, text)
    }

    private fun send(from: CommandSender, fromId: UUID, fromName: String, targetName: String, text: String) {
        if (deliveredHere(from, fromId, fromName, targetName, text)) return
        if (!bus.isEnabled || online == null) {
            notOnline(from, targetName)
            return
        }
        online.fetchAsync()
            .handle { list, err -> if (err == null) list else null }
            .thenAccept { list -> onMain { sendRemote(from, fromId, fromName, targetName, text, list) } }
    }

    /** Main thread: answers the last partner. */
    fun reply(from: Player, text: String) {
        val partner = book.partnerOf(from.uniqueId)
        if (partner.isEmpty) {
            Utils.error(from, LANG, "error.no-partner")
            return
        }
        send(from, partner.get().name, text)
    }

    /** True if the target is on this server (then it is handled: delivered, or refused for oneself). */
    private fun deliveredHere(from: CommandSender, fromId: UUID, fromName: String, targetName: String, text: String): Boolean {
        val target = Bukkit.getPlayerExact(targetName) ?: return false
        if (target == from) {
            Utils.error(from, LANG, "error.self")
            return true
        }
        from.sendMessage(toLine(target.name, text))
        target.sendMessage(fromLine(fromName, text))
        if (!MsgRules.isServer(fromId)) {
            book.remember(fromId, target.uniqueId, target.name)
            book.remember(target.uniqueId, fromId, fromName)
            sent(PrivateMessage(fromId, fromName, target.uniqueId, target.name, text, Instant.now()))
        }
        return true
    }

    private fun sendRemote(from: CommandSender, fromId: UUID, fromName: String, targetName: String, text: String, list: List<NetworkPlayer>?) {
        if (from is Player && !from.isOnline) return
        // They may have joined this server while the list was fetched.
        if (deliveredHere(from, fromId, fromName, targetName, text)) return
        val target = if (list == null) null else MsgRules.findRemote(targetName, selfId, list).orElse(null)
        if (target == null || target.uuid() == fromId) {
            notOnline(from, targetName)
            return
        }
        bus.publish(MsgRules.CHANNEL, MsgRules.body(fromId, fromName, target.uuid(), target.username(), text))
        from.sendMessage(toLine(target.username(), text))
        if (!MsgRules.isServer(fromId)) {
            book.remember(fromId, target.uuid(), target.username())
            sent(PrivateMessage(fromId, fromName, target.uuid(), target.username(), text, Instant.now()))
        }
    }

    private fun notOnline(from: CommandSender, targetName: String) {
        Utils.error(from, LANG, "error.not-online", "%player%", targetName)
    }

    private fun onMain(task: () -> Unit) {
        if (!plugin.isEnabled) return
        try {
            Bukkit.getScheduler().runTask(plugin, Runnable { task() })
        } catch (disabled: IllegalStateException) {
            // the plugin is shutting down
        } catch (disabled: IllegalPluginAccessException) {
            // the plugin is shutting down
        }
    }

    /** The line the sender sees. */
    fun toLine(targetName: String, text: String): Component = line("msg.to", targetName, text)

    /** The line the receiver sees. */
    fun fromLine(senderName: String, text: String): Component = line("msg.from", senderName, text)

    private fun line(key: String, name: String, text: String): Component {
        // The player's text goes in last (never read as a placeholder), without colour codes of its own.
        val template = lang.getMessage(LANG, key).replace("%player%", name)
        return LegacyComponentSerializer.legacySection().deserialize(template.replace("%message%", text.replace('§', '&')))
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent) {
        book.forget(event.player.uniqueId)
    }

    private companion object {
        const val LANG = "chat"
    }
}
