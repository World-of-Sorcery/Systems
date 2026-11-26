package me.hektortm.wossystems.player

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.network.NetworkJoinLeave
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent

class JoinListener(private val plugin: WoSSystems, @Suppress("unused") private val hub: DAOHub) : Listener {

    @Suppress("DEPRECATION") // setJoinMessage with a legacy text, as before
    @EventHandler
    fun onPlayerJoin(event: PlayerJoinEvent) {
        val player = event.player
        val isNew = !player.hasPlayedBefore()

        // Join message must be set synchronously on the event (with Redis, NetworkJoinLeaveListener replaces it).
        event.joinMessage = NetworkJoinLeave.joinLine(player.name, isNew)
        plugin.bossBarManager.createBossBar(player)
        plugin.regionBossBarManager.createBossBar(player)
    }
}
