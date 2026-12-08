package me.hektortm.wossystems.systems.guis

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/** A screen is one of our GUIs by its holder, never by a title that looks the same. */
class GUIScreenHolderTest {

    @Test
    fun aGuisOwnHolderAndItsConfirmScreenAreOurs() {
        assertThat(GUIManager.isGuiScreen(GUIManager.GUIHolder("shop"))).isTrue()
        assertThat(GUIManager.isGuiScreen(GUIClickHandler.ConfirmHolder("shop", 0, 4, ClickType.LEFT))).isTrue()
    }

    @Test
    fun anotherInventoryWithTheSameTitleIsNot() {
        // A chest named like the GUI ("Shop"): created without our holder.
        val chest = mock(Inventory::class.java)
        `when`(chest.holder).thenReturn(null)
        assertThat(GUIManager.isGuiScreen(chest.holder)).isFalse()
        assertThat(GUIManager.isGuiScreen(mock(InventoryHolder::class.java))).isFalse()
    }
}
