package me.hektortm.wossystems.systems.moderation

import io.papermc.paper.event.player.AsyncChatEvent
import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.net.NetworkBus
import me.hektortm.wossystems.systems.chat.ChatListener
import me.hektortm.wossystems.systems.chat.ChatManager
import me.hektortm.wossystems.systems.chat.MsgService
import me.hektortm.wossystems.systems.moderation.filter.ChatFilter
import me.hektortm.wossystems.systems.unlockables.UnlockableManager
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerCommandPreprocessEvent
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`

/** What a muted player types reaches nobody; they get the notice. */
class MutedPlayerTest {
    private val notice = Component.text("muted")
    private val player = mock(Player::class.java)
    private val bus = mock(NetworkBus::class.java)
    private val filter = mock(ChatFilter::class.java)
    private val muted: (Player) -> Component? = { notice }

    @Test
    fun chatIsCancelledBeforeItIsShared() {
        val chat = mock(ChatManager::class.java)
        val event = mock(AsyncChatEvent::class.java)
        `when`(event.player).thenReturn(player)
        ChatListener(chat, mock(UnlockableManager::class.java), bus, muted, filter).onPlayerChat(event)
        verify(event).isCancelled = true
        verify(player).sendMessage(notice)
        verifyNoInteractions(chat, bus, filter) // neither shared nor remembered nor flagged
    }

    /** Nothing captures chat as mail any more: the old unlockable is no way around a mute. */
    @Test
    fun theOldMailUnlockableIsNoWayAround() {
        val unlockables = mock(UnlockableManager::class.java)
        `when`(unlockables.getPlayerTempUnlockable(player, "core_mail")).thenReturn(true)
        val event = mock(AsyncChatEvent::class.java)
        `when`(event.player).thenReturn(player)
        ChatListener(mock(ChatManager::class.java), unlockables, bus, muted, filter).onPlayerChat(event)
        verify(event).isCancelled = true
    }

    @Test
    fun privateMessagesAreNotSent() {
        MsgService(mock(Plugin::class.java), bus, null, "hub", mock(LangManager::class.java), muted) { error("stored") }.send(player, "Alex", "hi")
        verify(player).sendMessage(notice)
        verifyNoInteractions(bus)
    }

    private fun command(line: String, muted: (Player) -> Component?): PlayerCommandPreprocessEvent {
        val event = mock(PlayerCommandPreprocessEvent::class.java)
        `when`(event.player).thenReturn(player)
        `when`(event.message).thenReturn(line)
        MuteListener(muted).onCommand(event)
        return event
    }

    @Test
    fun vanillaTalkIsCancelled() {
        verify(command("/me waves", muted)).isCancelled = true
        verify(player).sendMessage(notice)
        verify(command("/warp spawn", muted), never()).isCancelled = true
        verify(command("/me waves") { null }, never()).isCancelled = true
        verify(player).sendMessage(notice) // still the one
    }
}
