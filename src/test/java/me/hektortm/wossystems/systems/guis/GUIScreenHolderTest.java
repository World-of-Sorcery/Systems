package me.hektortm.wossystems.systems.guis;

import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A screen is one of our GUIs by its holder, never by a title that looks the same. */
class GUIScreenHolderTest {

    @Test
    void aGuisOwnHolderAndItsConfirmScreenAreOurs() {
        assertThat(GUIManager.isGuiScreen(new GUIManager.GUIHolder("shop"))).isTrue();
        assertThat(GUIManager.isGuiScreen(new GUIClickHandler.ConfirmHolder("shop", 0, 4, ClickType.LEFT))).isTrue();
    }

    @Test
    void anotherInventoryWithTheSameTitleIsNot() {
        // A chest named like the GUI ("Shop"): created without our holder.
        Inventory chest = mock(Inventory.class);
        when(chest.getHolder()).thenReturn(null);
        assertThat(GUIManager.isGuiScreen(chest.getHolder())).isFalse();
        assertThat(GUIManager.isGuiScreen(mock(InventoryHolder.class))).isFalse();
    }
}
