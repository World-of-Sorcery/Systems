package me.hektortm.wossystems.systems.chat

import io.papermc.paper.chat.ChatRenderer
import io.papermc.paper.event.player.AsyncChatEvent
import me.hektortm.wosCore.net.NetworkBus
import me.hektortm.wossystems.systems.moderation.filter.ChatFilter
import me.hektortm.wossystems.systems.unlockables.UnlockableManager
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener

/** Global chat: renders each line once and shares it with the other servers. A muted player gets `mutedNotice` instead. */
class ChatListener(
    private val chatManager: ChatManager,
    private val unlockableManager: UnlockableManager,
    private val bus: NetworkBus,
    private val mutedNotice: (Player) -> Component?,
    private val filter: ChatFilter,
) : Listener {

    @EventHandler(ignoreCancelled = true)
    fun onPlayerChat(event: AsyncChatEvent) {
        val player = event.player

        mutedNotice(player)?.let {
            event.isCancelled = true
            player.sendMessage(it)
            return
        }

        // Chat is being captured as mail input — leave the event alone.
        if (unlockableManager.getPlayerTempUnlockable(player, "core_mail")) return

        // A filtered word is hidden here, before anyone sees it; the original only goes to the filter's memory.
        val checked = filter.check(player, PlainTextComponentSerializer.plainText().serialize(event.message()))
        // A chat message with another text still carries the signed original, which clients can show. Cancelled before
        // the line is made, so an error there can't let the original through.
        if (checked.censored) event.isCancelled = true
        val message = if (checked.censored) Component.text(checked.shown) else event.message()

        // Render once for everyone; the line holds a one-off item snapshot and click callbacks.
        val line = chatManager.render(player, message)
        if (checked.censored) {
            for (viewer in event.viewers()) viewer.sendMessage(line)
        } else {
            event.renderer(ChatRenderer.viewerUnaware { _, _, _ -> line })
        }

        // The other servers show the same line (no-op without Redis).
        NetworkChat.publish(bus, NetworkChat.GLOBAL, line, player.name, checked.line)
    }
}
