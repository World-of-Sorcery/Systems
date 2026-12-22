package me.hektortm.wossystems.systems.chat

import io.papermc.paper.chat.ChatRenderer
import io.papermc.paper.event.player.AsyncChatEvent
import me.hektortm.wosCore.net.NetworkBus
import me.hektortm.wossystems.systems.unlockables.UnlockableManager
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener

/** Global chat: renders each line once and shares it with the other servers. A muted player gets `mutedNotice` instead. */
class ChatListener(
    private val chatManager: ChatManager,
    private val unlockableManager: UnlockableManager,
    private val bus: NetworkBus,
    private val mutedNotice: (Player) -> Component?,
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

        // Render once for everyone; the line holds a one-off item snapshot and click callbacks.
        val line = chatManager.render(player, event.message())
        event.renderer(ChatRenderer.viewerUnaware { _, _, _ -> line })

        // The other servers show the same line (no-op without Redis).
        NetworkChat.publish(bus, NetworkChat.GLOBAL, line, player.name)
    }
}
