package me.hektortm.wossystems.systems.citems

import org.bukkit.Tag
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryPickupItemEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.EnumSet

/**
 * The unstashable flag: an item with it stays with the player. It can't be put
 * into a chest or any other container, a bundle, or be picked up by a hopper.
 */
class StashListener : Listener {

    @EventHandler
    fun onClick(e: InventoryClickEvent) {
        val cursor = e.cursor
        val clicked = e.currentItem

        // A bundle is a container too, in any inventory
        if ((isBundle(cursor) && isUnstashable(clicked)) || (isBundle(clicked) && isUnstashable(cursor))) {
            e.isCancelled = true
            return
        }
        if (!stores(e.view.topInventory.type)) return

        val inContainer = e.clickedInventory === e.view.topInventory
        if (if (inContainer) entersBySlot(e, cursor) else e.isShiftClick && isUnstashable(clicked)) {
            e.isCancelled = true
        }
    }

    @EventHandler
    fun onDrag(e: InventoryDragEvent) {
        if (!isUnstashable(e.oldCursor) || !stores(e.view.topInventory.type)) return
        val containerSlots = e.view.topInventory.size
        if (e.rawSlots.any { it < containerSlots }) e.isCancelled = true
    }

    /** A hopper (or hopper minecart) under a dropped item. */
    @EventHandler
    fun onHopperPickup(e: InventoryPickupItemEvent) {
        if (isUnstashable(e.item.itemStack)) e.isCancelled = true
    }

    companion object {
        /** Opened inventories that hold nothing: the player's own, and work stations that hand everything back when closed. */
        private val NOT_STORAGE: Set<InventoryType> = EnumSet.of(
            InventoryType.CRAFTING, InventoryType.CREATIVE, InventoryType.PLAYER,
            InventoryType.WORKBENCH, InventoryType.ANVIL, InventoryType.ENCHANTING, InventoryType.GRINDSTONE,
            InventoryType.SMITHING, InventoryType.STONECUTTER, InventoryType.LOOM, InventoryType.CARTOGRAPHY,
            InventoryType.MERCHANT,
        )

        /** Whether items left in an inventory of this type stay there (a chest, a furnace, an ender chest …). */
        @JvmStatic
        fun stores(type: InventoryType): Boolean = !NOT_STORAGE.contains(type)

        @JvmStatic
        fun isUnstashable(item: ItemStack?): Boolean {
            if (item == null || !item.hasItemMeta()) return false
            val meta = item.itemMeta
            return meta != null && true == meta.persistentDataContainer.get(Keys.UNSTASHABLE.get(), PersistentDataType.BOOLEAN)
        }

        private fun isBundle(item: ItemStack?): Boolean = item != null && Tag.ITEMS_BUNDLES.isTagged(item.type)

        /** A click on a container slot that would put an unstashable item into it. */
        private fun entersBySlot(e: InventoryClickEvent, cursor: ItemStack?): Boolean {
            if (e.click == ClickType.NUMBER_KEY) {
                return isUnstashable(e.whoClicked.inventory.getItem(e.hotbarButton))
            }
            if (e.click == ClickType.SWAP_OFFHAND) {
                return isUnstashable(e.whoClicked.inventory.itemInOffHand)
            }
            return isUnstashable(cursor)
        }
    }
}
