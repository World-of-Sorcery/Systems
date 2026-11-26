package me.hektortm.wossystems.network

import me.hektortm.wosCore.net.NetworkBus
import me.hektortm.wosCore.presence.NetworkOnline
import me.hektortm.wosCore.presence.NetworkPresenceRules
import org.bukkit.Bukkit
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.AsyncPlayerPreLoginEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerLoginEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.IllegalPluginAccessException
import org.bukkit.plugin.Plugin
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/**
 * Feeds [NetworkJoinLeave] from Bukkit's events while the Redis bus is on (without it nothing
 * changes: `JoinListener` sets the join line, there is no leave line).
 *
 * The network's online list is asked for at pre-login: this server reports the player as its own
 * as soon as they join, and after that the list no longer shows the server they came from.
 */
class NetworkJoinLeaveListener(
    private val plugin: Plugin,
    private val bus: NetworkBus,
    private val online: NetworkOnline?,
    private val rules: NetworkJoinLeave,
) : Listener {
    private val atLogin: MutableMap<UUID, CompletableFuture<NetworkOnline.Snapshot>> = ConcurrentHashMap()

    @EventHandler(priority = EventPriority.MONITOR)
    fun onPreLogin(event: AsyncPlayerPreLoginEvent) {
        if (!bus.isEnabled || online == null || event.loginResult != AsyncPlayerPreLoginEvent.Result.ALLOWED) return
        atLogin[event.uniqueId] = online.fetchSnapshot()
    }

    /**
     * A login this server accepted: tells the server the player comes from not to say "left". Sent here,
     * before the configuration phase, because the old server may see the quit before this server's join
     * (a slow resource pack); sent again at the join for the other order ([onJoin]). A login refused
     * after this means Velocity sends them back to the old server, where `backHere` covers it.
     */
    @Suppress("DEPRECATION") // PlayerLoginEvent: the event this has to run in, before the configuration phase
    @EventHandler(priority = EventPriority.MONITOR)
    fun onLogin(event: PlayerLoginEvent) {
        if (!bus.isEnabled || event.result != PlayerLoginEvent.Result.ALLOWED) return
        rules.arrived(event.player.uniqueId, event.player.name)
    }

    /** After `JoinListener` (NORMAL): replaces its line with the network's. */
    @EventHandler(priority = EventPriority.HIGH)
    fun onJoin(event: PlayerJoinEvent) {
        if (!bus.isEnabled) return
        event.joinMessage(null)
        val player = event.player
        val uuid = player.uniqueId
        val name = player.name
        val isNew = !player.hasPlayedBefore()
        val joinedAt = Instant.now()
        // Again at the join: if the old server only lets go once the configuration phase is over, the
        // login's arrival can be older than JOIN_GRACE by the time it sees the quit.
        rules.arrived(uuid, name)
        // No list from pre-login (a reload): one asked for now comes after the join and can't tell; no line.
        val list = atLogin.remove(uuid) ?: return
        // wos-api not answering: not known, so no "joined" (a switch must never look like a join).
        list.handle { snapshot, err -> if (err == null) snapshot else null }
            .thenAccept { snapshot -> onMain { rules.joined(uuid, name, isNew, snapshot, joinedAt) } }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent) {
        if (!bus.isEnabled) return
        val uuid = event.player.uniqueId
        val name = event.player.name
        atLogin.remove(uuid)
        val quitAt = Instant.now()
        if (!plugin.isEnabled) return
        Bukkit.getScheduler().runTaskLater(plugin, Runnable { rules.quitSettled(uuid, name, quitAt, Bukkit.getPlayer(uuid) != null) }, QUIT_DELAY_TICKS)
    }

    private fun onMain(task: Runnable) {
        if (!plugin.isEnabled) return
        try {
            Bukkit.getScheduler().runTask(plugin, task)
        } catch (disabled: IllegalStateException) {
            // the plugin is shutting down
        } catch (disabled: IllegalPluginAccessException) {
            // the plugin is shutting down
        }
    }

    private companion object {
        val QUIT_DELAY_TICKS: Long = NetworkPresenceRules.QUIT_DELAY.toMillis() / 50
    }
}
