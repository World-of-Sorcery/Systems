package me.hektortm.wossystems.systems.citems

import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent
import me.hektortm.wossystems.WoSSystems
import org.bukkit.Bukkit
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockDispenseArmorEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType

/**
 * The unwearable flag: an item with it can't be worn, whatever it is (armor,
 * a head, an item with the equippable component).
 */
class WearListener : Listener {
    private val plugin: WoSSystems = WoSSystems.getPlugin(WoSSystems::class.java)

    /** Right-clicking with armor in hand puts it on: stopped here, so nothing is swapped. */
    @EventHandler
    fun onRightClick(e: PlayerInteractEvent) {
        if (!e.action.isRightClick || !isUnwearable(e.item) || !isWearable(e.item!!)) return
        // A block item (a head) clicked on a block is placed, not worn
        if (e.action == Action.RIGHT_CLICK_BLOCK && e.item!!.type.isBlock) return
        e.setUseItemInHand(Event.Result.DENY)
    }

    @EventHandler
    fun onDispense(e: BlockDispenseArmorEvent) {
        if (isUnwearable(e.item)) e.isCancelled = true
    }

    /**
     * Every other way into an armor slot (clicking, shift-clicking, dragging,
     * number keys, commands): the item goes back to the inventory.
     */
    @EventHandler
    fun onArmorChange(e: PlayerArmorChangeEvent) {
        if (!isUnwearable(e.newItem)) return
        val p = e.player
        val slot = e.slot
        Bukkit.getScheduler().runTask(plugin, Runnable {
            val worn = p.inventory.getItem(slot)
            if (!isUnwearable(worn)) return@Runnable // already taken off again
            p.inventory.setItem(slot, null)
            plugin.itemDelivery.give(p, worn,"Taken off: can't be worn")
        })
    }

    companion object {
        @JvmStatic
        fun isUnwearable(item: ItemStack?): Boolean {
            if (item == null || !item.hasItemMeta()) return false
            val meta = item.itemMeta
            return meta != null && true == meta.persistentDataContainer.get(Keys.UNWEARABLE.get(), PersistentDataType.BOOLEAN)
        }

        /** Whether the game would put the item on: armor and heads, or the equippable component. */
        private fun isWearable(item: ItemStack): Boolean =
            item.type.equipmentSlot.isArmor || item.itemMeta.hasEquippable()
    }
}
