package me.hektortm.wossystems.systems.tablist

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.protocol.player.GameMode
import com.github.retrooper.packetevents.protocol.player.TextureProperty
import com.github.retrooper.packetevents.protocol.player.UserProfile
import com.github.retrooper.packetevents.wrapper.PacketWrapper
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.PlayerInfo
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.presence.NetworkOnline
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerLoginEvent
import org.bukkit.plugin.IllegalPluginAccessException
import org.bukkit.plugin.Plugin
import java.util.EnumSet
import java.util.UUID
import java.util.function.Supplier
import java.util.logging.Level

/**
 * Shows the players on the other servers in this server's tab list as fake entries (player info
 * packets, never a real player), from [NetworkOnline] every 5 seconds: their LuckPerms prefix,
 * their name and their skin (so the head shows), with " · Hub" after players on a hub only, sorted by
 * their LuckPerms group weight like this server's own players. The rules of who is shown are in
 * [TablistRules].
 *
 * Threads: the request runs on [NetworkOnline]'s own thread; everything else, including the
 * packets, runs on the main thread (the answer hops back with the scheduler). A refresh that fails
 * keeps the entries for [TablistRules.MAX_FAILURES] refreshes in a row, then removes them all, so
 * nobody stays in the list who left long ago. Entries are removed at [stop] too.
 */
class NetworkTablist(
    private val plugin: Plugin,
    private val online: NetworkOnline,
    private val selfId: String,
    private val nametags: Nametags,
) : Listener {

    /** What the players' lists hold now: uuid to the entry. Main thread only. */
    private val shown = LinkedHashMap<UUID, TablistRules.Entry>()

    /** Players between a login that was allowed and the join. Main thread only. */
    private val arriving = HashSet<UUID>()
    private var failures = 0

    /** Whether a refresh's answer has not been handled yet. Main thread only. */
    private var refreshing = false

    /** Main thread, once at enable. */
    fun start() {
        Bukkit.getPluginManager().registerEvents(this, plugin)
        Bukkit.getScheduler().runTaskTimer(plugin, Runnable { refresh() }, 40L, PERIOD_TICKS)
    }

    /** Main thread, at disable: takes every fake entry out of every list. */
    fun stop() {
        if (shown.isNotEmpty()) {
            sendRemove(ArrayList(shown.keys), Bukkit.getOnlinePlayers())
            shown.clear()
        }
        nametags.setRemote(setOf())
    }

    /**
     * Skipped while the last one is unanswered: a hanging request is shared ([NetworkOnline.fetchAsync]),
     * so each refresh would add its own handler and one failure would count several times.
     */
    private fun refresh() {
        if (refreshing) return
        refreshing = true
        online.fetchAsync().whenComplete { players, error ->
            try {
                Bukkit.getScheduler().runTask(plugin, Runnable {
                    refreshing = false
                    if (error != null) {
                        failed()
                    } else {
                        failures = 0
                        apply(TablistRules.wanted(players, selfId, localUuids()))
                    }
                })
            } catch (stopping: IllegalStateException) {
                // the plugin is disabling: stop() cleans up
            } catch (stopping: IllegalPluginAccessException) {
                // the plugin is disabling: stop() cleans up
            }
        }
    }

    private fun failed() {
        failures++
        if (TablistRules.clearAfterFailures(failures)) apply(mapOf())
    }

    private fun apply(wanted: Map<UUID, TablistRules.Entry>) {
        val diff = TablistRules.diff(shown, wanted, localUuids())
        // Dropped from the book without a packet: these are real players here now.
        shown.keys.removeIf { !wanted.containsKey(it) }
        // A team each keeps them in name order among the players here (Nametags).
        val names = HashSet<String>()
        for (entry in wanted.values) names.add(trimName(entry.name))
        nametags.setRemote(names)
        if (diff.isEmpty()) return

        val everyone = Bukkit.getOnlinePlayers()
        if (diff.remove.isNotEmpty()) sendRemove(ArrayList(diff.remove), everyone)
        if (diff.add.isNotEmpty()) sendAdd(diff.add, everyone)
        if (diff.rename.isNotEmpty()) sendRename(diff.rename, everyone)
        shown.putAll(diff.add)
        shown.putAll(diff.rename)
    }

    /** Players on this server, plus those logging in (not yet in the online list, but about to be). */
    private fun localUuids(): Set<UUID> {
        val ids = HashSet(arriving)
        for (p in Bukkit.getOnlinePlayers()) ids.add(p.uniqueId)
        return ids
    }

    /**
     * A player logging in who is shown as a fake entry: the fake is removed from every client now,
     * before the server adds the real one (the join broadcast comes later in the login, after this
     * event). A 1.21 client keeps the profile of an entry it already holds and ignores the new one,
     * so without this the player would stay skinless for everyone who held the fake. The uuid counts
     * as local until the join (or 30 s), so a refresh in between does not show it again.
     */
    @Suppress("DEPRECATION") // PlayerLoginEvent: the event this has to run in, before the join broadcast
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onLogin(event: PlayerLoginEvent) {
        if (event.result != PlayerLoginEvent.Result.ALLOWED) return
        val id = event.player.uniqueId
        arriving.add(id)
        Bukkit.getScheduler().runTaskLater(plugin, Runnable { arriving.remove(id) }, 600L)
        if (shown.remove(id) != null) sendRemove(listOf(id), Bukkit.getOnlinePlayers())
    }

    /** A player who joins gets the entries already shown, a tick later, after the server's own join packets. */
    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        val joined = event.player
        arriving.remove(joined.uniqueId)
        shown.remove(joined.uniqueId)
        if (shown.isEmpty()) return
        Bukkit.getScheduler().runTask(plugin, Runnable {
            if (!joined.isOnline || shown.isEmpty()) return@Runnable
            val mine = LinkedHashMap(shown)
            mine.remove(joined.uniqueId)
            if (mine.isNotEmpty()) sendAdd(mine, listOf(joined))
        })
    }

    private fun sendAdd(entries: Map<UUID, TablistRules.Entry>, to: Iterable<Player>) {
        val infos = ArrayList<PlayerInfo>()
        entries.forEach { (id, entry) ->
            infos.add(PlayerInfo(profile(id, entry), true, 0, GameMode.SURVIVAL, Utils.parseColorCodes(entry.text), null, entry.order))
        }
        send({
            WrapperPlayServerPlayerInfoUpdate(
                EnumSet.of(
                    Action.ADD_PLAYER, Action.UPDATE_LISTED, Action.UPDATE_LATENCY,
                    Action.UPDATE_GAME_MODE, Action.UPDATE_DISPLAY_NAME, Action.UPDATE_LIST_ORDER,
                ),
                infos,
            )
        }, to)
    }

    private fun sendRename(entries: Map<UUID, TablistRules.Entry>, to: Iterable<Player>) {
        val infos = ArrayList<PlayerInfo>()
        entries.forEach { (id, entry) ->
            val info = PlayerInfo(id)
            info.displayName = Utils.parseColorCodes(entry.text)
            info.listOrder = entry.order
            infos.add(info)
        }
        send({ WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.UPDATE_DISPLAY_NAME, Action.UPDATE_LIST_ORDER), infos) }, to)
    }

    private fun sendRemove(ids: List<UUID>, to: Iterable<Player>) {
        send({ WrapperPlayServerPlayerInfoRemove(ids) }, to)
    }

    /** A packet is built for each player: a wrapper keeps its own buffer. */
    private fun send(packet: Supplier<out PacketWrapper<*>>, to: Iterable<Player>) {
        val api = PacketEvents.getAPI() ?: return
        for (p in to) {
            try {
                val user = api.playerManager.getUser(p)
                user?.sendPacket(packet.get())
            } catch (e: RuntimeException) {
                plugin.logger.log(Level.FINE, "Could not send a tab list packet to " + p.name, e)
            }
        }
    }

    private companion object {
        const val PERIOD_TICKS = 100L // 5 s

        /**
         * The entry's profile, with the skin its server reported: the client shows the head only for a
         * textures property Mojang signed, which is what the proxy forwards to every server.
         */
        fun profile(id: UUID, entry: TablistRules.Entry): UserProfile {
            val skin = entry.skinValue ?: return UserProfile(id, trimName(entry.name))
            return UserProfile(id, trimName(entry.name), listOf(TextureProperty("textures", skin, entry.skinSignature)))
        }

        /** A profile name is at most 16 characters. */
        fun trimName(name: String): String = if (name.length > 16) name.substring(0, 16) else name
    }
}
