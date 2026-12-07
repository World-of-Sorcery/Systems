package me.hektortm.wossystems.systems.backpack

import me.hektortm.wossystems.WoSSystems
import org.bukkit.Bukkit
import org.bukkit.Sound
import org.bukkit.block.ShulkerBox
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.BlockStateMeta
import org.bukkit.metadata.FixedMetadataValue
import org.bukkit.plugin.java.JavaPlugin

class BackpackListener : Listener {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    @Suppress("DEPRECATION") // createInventory with a String title, getDisplayName: as before
    @EventHandler
    fun onRightClickShulker(event: PlayerInteractEvent) {
        val player = event.player
        val item = event.item
        if (item == null || !item.type.toString().endsWith("SHULKER_BOX")) return

        event.isCancelled = true // Prevent placement

        val meta = item.itemMeta as? BlockStateMeta ?: return
        val shulkerBox = meta.blockState as? ShulkerBox ?: return

        val shulkerInventory = Bukkit.createInventory(event.player, InventoryType.SHULKER_BOX, item.itemMeta.displayName)
        shulkerInventory.contents = shulkerBox.inventory.contents

        player.openInventory(shulkerInventory)
        player.playSound(player, Sound.ENTITY_HORSE_SADDLE, 1f, 1f)
        player.setMetadata("shulker_box", FixedMetadataValue(plugin, item))
    }

    @EventHandler
    fun onInventoryClose(event: InventoryCloseEvent) {
        if (!event.player.hasMetadata("shulker_box")) return

        val item = event.player.getMetadata("shulker_box")[0].value() as ItemStack
        val meta = item.itemMeta as? BlockStateMeta ?: return
        val shulkerBox = meta.blockState as? ShulkerBox ?: return

        shulkerBox.inventory.contents = event.inventory.contents
        meta.blockState = shulkerBox
        item.itemMeta = meta
        event.player.removeMetadata("shulker_box", plugin)
    }

    @EventHandler
    fun onBlockPlace(event: BlockPlaceEvent) {
        if (event.block.type.toString().endsWith("SHULKER_BOX")) {
            event.isCancelled = true // Prevent placement of shulker boxes
        }
    }
}
