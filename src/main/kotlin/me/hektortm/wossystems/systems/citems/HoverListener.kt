package me.hektortm.wossystems.systems.citems

import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerItemHeldEvent

class HoverListener(private val data: CitemManager) : Listener {

    @EventHandler
    fun onItemheld(event: PlayerItemHeldEvent) {
        val player = event.player
        data.updateItem(player)
    }
}
