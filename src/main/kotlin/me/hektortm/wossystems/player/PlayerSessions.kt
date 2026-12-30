package me.hektortm.wossystems.player

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.util.IdRules
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.AsyncPlayerPreLoginEvent
import org.bukkit.event.player.PlayerLoginEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Consumer

/**
 * Owns every online player's [PlayerSession].
 *
 * - **Login** ([AsyncPlayerPreLoginEvent], off the main thread): the
 *   player row is upserted and the full session loaded from wos-api. If that
 *   fails or the player is banned ([refuseWhen]) the login is refused — never let a player in with empty data that
 *   could then be written over their real data.
 * - **Quit**: the session is dropped one tick later, after every other
 *   quit handler has run.
 * - **Offline players**: [getOrFetch] loads a read-only snapshot
 *   (blocking, briefly cached) for commands that target offline players.
 *
 * DAOs that keep a cross-player index subscribe with [onLoad]/[onUnload].
 */
class PlayerSessions(private val plugin: Plugin, private val api: WosApi) : Listener {

    private data class Snapshot(val session: PlayerSession, val fetchedAt: Long)

    private val online: MutableMap<UUID, PlayerSession> = ConcurrentHashMap()
    private val offline: MutableMap<UUID, Snapshot> = ConcurrentHashMap()
    private val loadHooks = CopyOnWriteArrayList<Consumer<PlayerSession>>()
    private val unloadHooks = CopyOnWriteArrayList<Consumer<PlayerSession>>()
    private val resetHooks = CopyOnWriteArrayList<Consumer<PlayerSession>>()
    private val frozen = FrozenPlayers(plugin.logger)
    private val leavingHooks = CopyOnWriteArrayList<Consumer<UUID>>()
    private val leasedAtPreLogin: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var handoff: Handoff? = null

    @Volatile
    private var refusal: (PlayerSession) -> Component? = { null }

    /** Players another server took over; [ApiWriter] drops their writes. */
    fun frozen(): FrozenPlayers = frozen

    /** Runs after a player's session is loaded (async thread). */
    fun onLoad(hook: Consumer<PlayerSession>) {
        loadHooks.add(hook)
    }

    /** Refuses a login with the component `rule` gives for the loaded session (async thread), before any [onLoad] hook. */
    fun refuseWhen(rule: (PlayerSession) -> Component?) {
        refusal = rule
    }

    /** Runs when a player's session is dropped (main thread). */
    fun onUnload(hook: Consumer<PlayerSession>) {
        unloadHooks.add(hook)
    }

    /**
     * Runs on the main thread after an online player's session was swapped for a fresh one
     * because their test progress was reset ([reloadAfterReset]): state kept outside
     * the session (quest runs …) must be dropped WITHOUT saving and rebuilt from it.
     */
    fun onReset(hook: Consumer<PlayerSession>) {
        resetHooks.add(hook)
    }

    /** The online player's session, or `null` if not online/loaded. */
    fun get(uuid: UUID): PlayerSession? = online[uuid]

    /**
     * The online session, else a recent read-only snapshot, else a fresh blocking
     * load; `null` if the player is unknown or the API is unavailable.
     * Mutating a snapshot changes nothing persistent — writes go through the DAOs.
     */
    fun getOrFetch(uuid: UUID): PlayerSession? {
        val s = online[uuid]
        if (s != null) return s
        val snap = offline[uuid]
        if (snap != null && System.currentTimeMillis() - snap.fetchedAt < OFFLINE_TTL_MS) return snap.session
        return try {
            val fetched = fetch(uuid)
            offline[uuid] = Snapshot(fetched, System.currentTimeMillis())
            fetched
        } catch (e: ApiException) {
            if (!e.isNotFound) plugin.logger.warning("[Sessions] offline lookup of " + uuid + " failed: " + e.message)
            null
        }
    }

    @Throws(ApiException::class)
    private fun fetch(uuid: UUID): PlayerSession = PlayerSession.fromJson(api.getJson("/v1/players/$uuid/session").asJsonObject)

    // ── lifecycle ─────────────────────────────────────────────────────────────

    /**
     * Turns on the session hand-off between servers (set at enable, before players can join).
     * Without it (tests) logins load at once and no lease is taken.
     */
    fun useHandoff(handoff: Handoff) {
        this.handoff = handoff
    }

    /** Another server takes this player over: their later writes are dropped (see [FrozenPlayers]). */
    fun freeze(uuid: UUID) {
        frozen.freeze(uuid)
    }

    /** Drops what the reset of `periods` clears from every session here. */
    fun clear(periods: Collection<IdRules.Period>) {
        for (session in online.values) session.clear(periods)
        offline.clear()
    }

    /** Every player with a loaded session (shutdown: their leases are released). */
    fun onlineIds(): Set<UUID> = java.util.Set.copyOf(online.keys)

    /**
     * Registers writes a player's quit makes (temp unlockables, quest saves …). They also run,
     * on the main thread, when another server takes the player over before the quit arrives.
     */
    fun onLeaving(hook: Consumer<UUID>) {
        leavingHooks.add(hook)
    }

    /**
     * True when the quit-time writes of this player already ran for a hand-off: quit handlers
     * skip them (the player is frozen then, they would only be dropped).
     */
    fun wasLeavingSaved(uuid: UUID): Boolean = handoff?.wasLeavingSaved(uuid) == true

    /** Runs the leaving hooks on the main thread; the future completes once their writes are queued. */
    fun leavingSaveOnMainThread(uuid: UUID): CompletableFuture<Void> {
        val done = CompletableFuture<Void>()
        try {
            Bukkit.getScheduler().runTask(plugin, Runnable {
                try {
                    for (hook in leavingHooks) hook.accept(uuid)
                    done.complete(null)
                } catch (e: RuntimeException) {
                    done.completeExceptionally(e)
                }
            })
        } catch (e: RuntimeException) { // plugin disabled: no main-thread task possible
            done.completeExceptionally(e)
        }
        return done
    }

    @EventHandler(priority = EventPriority.LOW)
    fun onPreLogin(event: AsyncPlayerPreLoginEvent) {
        if (event.loginResult != AsyncPlayerPreLoginEvent.Result.ALLOWED) return
        val uuid = event.uniqueId
        val h = handoff
        // Hand-off first: load only once the server the player comes from has written
        // everything and released them (blocks this async thread at most 5 s).
        if (h != null && !h.acquire(uuid, event.name)) {
            @Suppress("DEPRECATION") // disallow with a legacy text, as before
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, KICK_MESSAGE)
            return
        }
        frozen.unfreeze(uuid) // the lease is ours: writes for this player go out again
        try {
            api.send("PUT", "/v1/players/$uuid", mapOf("username" to event.name))
            // A new visit starts without the last one's temp_ things. Their quit ended it already,
            // unless the server crashed or was stopped. A switch of servers is the same visit.
            if (h == null || !h.switchedHere(uuid)) api.send("DELETE", visitPath(uuid), null)
            val session = fetch(uuid)
            val refused = refusal(session)
            if (refused != null) {
                event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, refused)
                releaseLease(uuid)
                return
            }
            online[uuid] = session
            offline.remove(uuid)
            for (hook in loadHooks) hook.accept(session)
            if (h != null) leasedAtPreLogin.add(uuid)
        } catch (e: ApiException) {
            plugin.logger.severe("[Sessions] could not load " + event.name + " (" + uuid + "): " + e.message)
            @Suppress("DEPRECATION") // disallow with a legacy text, as before
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, KICK_MESSAGE)
            releaseLease(uuid)
        }
    }

    /** Another plugin refused the pre-login after we took the lease and loaded: drop both. */
    @EventHandler(priority = EventPriority.MONITOR)
    fun onPreLoginResult(event: AsyncPlayerPreLoginEvent) {
        val uuid = event.uniqueId
        if (!leasedAtPreLogin.remove(uuid)) return
        if (event.loginResult == AsyncPlayerPreLoginEvent.Result.ALLOWED) return
        Bukkit.getScheduler().runTask(plugin, Runnable {
            if (Bukkit.getPlayer(uuid) == null) unload(uuid) // unload hooks run on the main thread
        })
        releaseLease(uuid)
    }

    /** Another plugin refused the login after we loaded the session — drop it and the lease. */
    @Suppress("DEPRECATION") // PlayerLoginEvent: the last moment before the join
    @EventHandler(priority = EventPriority.MONITOR)
    fun onLogin(event: PlayerLoginEvent) {
        if (event.result != PlayerLoginEvent.Result.ALLOWED) {
            val uuid = event.player.uniqueId
            unload(uuid)
            releaseLease(uuid)
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent) {
        val uuid = event.player.uniqueId
        Bukkit.getScheduler().runTask(plugin, Runnable {
            if (Bukkit.getPlayer(uuid) != null) return@Runnable // re-joined within the tick: keep session and lease
            unload(uuid)
            val h = handoff
            if (h != null) h.playerLeft(uuid) else frozen.unfreeze(uuid) // ends the freeze, releases the lease after the queued writes
        })
    }

    /** Async: after every queued write, release the lease — unless it was taken again since now. */
    private fun releaseLease(uuid: UUID) {
        val h = handoff ?: return
        h.releaseAfterQuit(uuid, h.generation(uuid))
    }

    /**
     * The player's progress was reset in the API (test realm): mark them as seen in this realm
     * again (the same PUT as at pre-login, so the starting balance comes back at once), load
     * the session again off the main thread, then on the main thread run the reset hooks (quest
     * runs …) and tell the player. Not online here: nothing to do (the next login loads fresh
     * data). If the reload fails the old session stays; if the player left during the fetch,
     * nothing is swapped, no hook runs and no chat line is sent.
     */
    fun reloadAfterReset(uuidText: String) {
        val uuid = try {
            UUID.fromString(uuidText)
        } catch (e: IllegalArgumentException) {
            plugin.logger.warning("[Sessions] player_reset with a bad id: $uuidText")
            return
        }
        val current = online[uuid] ?: return
        val username = current.username()
        Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
            val fresh = try {
                api.send("PUT", "/v1/players/$uuid", mapOf("username" to username))
                fetch(uuid)
            } catch (e: ApiException) {
                plugin.logger.warning("[Sessions] reload after reset of " + uuid + " failed: " + e.message)
                return@Runnable
            }
            if (online.computeIfPresent(uuid) { _, _ -> fresh } == null) return@Runnable // left meanwhile
            offline.remove(uuid)
            for (hook in loadHooks) hook.accept(fresh)
            Bukkit.getScheduler().runTask(plugin, Runnable {
                if (online[uuid] !== fresh) return@Runnable // unloaded or loaded again since
                for (hook in resetHooks) hook.accept(fresh)
                val p = Bukkit.getPlayer(uuid)
                if (p != null) Utils.noPrefix(p, "stats", "player.reset-test-progress")
            })
        })
    }

    private fun unload(uuid: UUID) {
        val s = online.remove(uuid) ?: return
        for (hook in unloadHooks) hook.accept(s)
    }

    companion object {
        /** DELETE: the player left the network. Removes what is `temp_` and gives back what was `tempremove_`d. */
        fun visitPath(uuid: UUID): String = "/v1/players/$uuid/visit"

        private const val OFFLINE_TTL_MS = 30_000L
        const val KICK_MESSAGE = "§cYour player data could not be loaded right now.\n§7Please try again in a moment."
    }
}
