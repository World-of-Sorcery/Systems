package me.hektortm.wossystems.systems.moderation

import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.logging.Logger

/**
 * Tells the API from which address a player joined ([joined]), for the Pensieve's list of accounts that share one, and
 * staff ([tell]) when it is a banned player's. Nobody is refused or punished for it. The address is never logged.
 */
class JoinAddress(
    private val joined: (UUID, String) -> CompletableFuture<List<String>>, private val tell: (UUID, String, List<String>) -> Unit, private val log: Logger,
) : Listener {

    @EventHandler(priority = EventPriority.MONITOR)
    fun onJoin(event: PlayerJoinEvent) {
        val uuid = event.player.uniqueId
        val name = event.player.name
        val address = event.player.address?.address?.hostAddress ?: return
        joined(uuid, address).whenComplete { banned, err ->
            if (err != null) log.warning("[Moderation] the address $name joined from could not be saved: ${err.cause?.message ?: err.message}")
            else if (banned.isNotEmpty()) tell(uuid, name, banned)
        }
    }
}
