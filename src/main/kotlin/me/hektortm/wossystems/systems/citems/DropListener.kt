package me.hektortm.wossystems.systems.citems

import me.hektortm.wossystems.WoSSystems
import org.bukkit.NamespacedKey
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.persistence.PersistentDataType

class DropListener : Listener {
    private val undroppableKey: NamespacedKey = NamespacedKey(WoSSystems.getPlugin(WoSSystems::class.java), "undroppable")

    @EventHandler
    fun onPlayerDropItem(event: PlayerDropItemEvent) {
        val item = event.itemDrop.itemStack
        val meta = item.itemMeta
        if (meta != null) {
            val data = meta.persistentDataContainer
            if (true == data.get(undroppableKey, PersistentDataType.BOOLEAN)) {
                event.isCancelled = true // Prevent the item from being dropped
            }
        }
    }
}
