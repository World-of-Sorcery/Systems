package me.hektortm.wossystems.systems.guis

import me.hektortm.wosCore.LangManager
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.chat.NicknameManager
import me.hektortm.wossystems.systems.economy.EcoManager
import me.hektortm.wossystems.systems.economy.cmd.Coinflip
import org.bukkit.entity.Player
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryView
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/** A click in any other inventory leaves after one look at the title. */
@Suppress("DEPRECATION") // getTitle, as the listener reads it
class InventoryClickListenerTest {
    private val lang = mock(LangManager::class.java)
    private val listener = InventoryClickListener(mock(EcoManager::class.java), mock(Coinflip::class.java), lang, mapOf(),
        mock(NicknameManager::class.java), mock(DAOHub::class.java))

    private fun click(title: String): InventoryClickEvent {
        `when`(lang.getMessage("economy", "coinflip.gui.title")).thenReturn("Coinflip")
        `when`(lang.getMessage("nicknames", "nick.gui.title")).thenReturn("Nickname requests")
        val view = mock(InventoryView::class.java)
        `when`(view.title).thenReturn(title)
        val event = mock(InventoryClickEvent::class.java)
        `when`(event.whoClicked).thenReturn(mock(Player::class.java))
        `when`(event.clickedInventory).thenReturn(mock(Inventory::class.java))
        `when`(event.view).thenReturn(view)
        return event
    }

    @Test
    fun anotherInventoryIsLeftAlone() {
        val event = click("Chest")
        listener.onInventoryClick(event)
        verify(event, never()).isCancelled = true
        verify(event, never()).currentItem
    }

    @Test
    fun theCoinflipListIsOurs() {
        val event = click("coinflip") // the title is compared without case
        listener.onInventoryClick(event)
        verify(event).isCancelled = true
    }
}
