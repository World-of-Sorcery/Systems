package me.hektortm.wossystems.systems.citems

import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerDropItemEvent

/** The undroppable flag: an item with it can't be dropped. */
class DropListener : Listener {

    @EventHandler
    fun onPlayerDropItem(event: PlayerDropItemEvent) {
        if (CitemTags.isSet(event.itemDrop.itemStack, Keys.UNDROPPABLE)) event.isCancelled = true
    }
}
