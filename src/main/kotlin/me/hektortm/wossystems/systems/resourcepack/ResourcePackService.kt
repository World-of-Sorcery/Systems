package me.hektortm.wossystems.systems.resourcepack

import com.google.gson.JsonElement
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import net.kyori.adventure.resource.ResourcePackInfo
import net.kyori.adventure.resource.ResourcePackRequest
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.AsyncPlayerPreLoginEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerLoginEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerResourcePackStatusEvent
import java.net.URI
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.function.LongSupplier
import java.util.logging.Logger

/**
 * Sends the portal's resource pack to every Java player and kicks those who refuse it, or whose
 * join request fails (a failed refresh later only logs: the player keeps the pack they have). The pack
 * (url, sha1) comes from wos-api. Webhook changes are batched: many [changed] calls
 * within [DEBOUNCE_MS] cause one fetch, and players get a new request only when the sha1
 * differs from the one they have. Everything that touches the server or the network is injected so tests need neither.
 *
 * Carry-over: the client keeps a server pack across a Velocity switch, so a player who arrives
 * from a server where they loaded the current pack ([packArrived], told by the session hand-off)
 * is not sent it again. Every other join is sent the pack. [resend] is `/pack`: a decline of
 * that request does not kick.
 */
class ResourcePackService(
    private val fetcher: Fetcher,
    private val scheduler: Scheduler,
    private val clients: ClientInfo,
    private val sink: Sink,
    private val log: Logger = Logger.getLogger("ResourcePack"),
    private val nanoClock: LongSupplier = LongSupplier { System.nanoTime() },
) : Listener {

    data class Pack(val url: String, val sha1: String, val id: UUID)

    /** Blocking; never on the main thread. */
    fun interface Fetcher {
        @Throws(Exception::class)
        fun fetch(): Pack
    }

    fun interface Task {
        fun cancel()
    }

    /** Runs a task off the main thread after a delay. */
    fun interface Scheduler {
        fun later(task: Runnable, delayMs: Long): Task
    }

    /** The server side: who is online, sending the pack, kicking with a lang key. */
    interface Sink {
        fun online(): Collection<UUID>

        fun send(player: UUID, pack: Pack)

        /** @param key a key in `lang/resourcepack.yml`: `declined`, `failed` or `too-old` */
        fun kick(player: UUID, key: String)

        /** The player's name for the log; the id when unknown. */
        fun name(player: UUID): String = player.toString()
    }

    @Volatile
    private var current: Pack? = null
    private var pending: Task? = null // guarded by this
    private var generation: Long = 0 // guarded by this: bumped by every schedule()

    /** Per player, the sha1 their client has loaded (or arrived with): a failure after that is a refresh, not the join request. */
    private val loadedSha: MutableMap<UUID, String> = ConcurrentHashMap()

    /** Per player, the sha1 of the pack last sent to them: what a "loaded" answer refers to. */
    private val sentSha: MutableMap<UUID, String> = ConcurrentHashMap()

    /** Per player, the sha1 the previous server reported and when ([nanoClock]); used once, by the join. */
    private val carried: MutableMap<UUID, Pair<String, Long>> = ConcurrentHashMap()

    /** Players whose open request came from `/pack`: declining it does not kick. */
    private val manual: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    /** First fetch, off the main thread. Retries every minute until a pack is known. */
    fun start() {
        schedule(0)
    }

    /** The portal changed pack content: refresh once things have been quiet for 10 s. */
    @Synchronized
    fun changed() {
        schedule(DEBOUNCE_MS)
    }

    @Synchronized
    private fun schedule(delayMs: Long) {
        pending?.cancel()
        val gen = ++generation
        pending = scheduler.later({ refresh(gen) }, delayMs)
    }

    private fun refresh(gen: Long) {
        val fresh: Pack
        try {
            fresh = fetcher.fetch()
        } catch (e: Exception) {
            synchronized(this) {
                // A change that came in during the fetch already has a (sooner) refresh pending: keep it.
                if (gen != generation) return
                log.warning("Resource pack not available yet (" + e.message + "); trying again in 60 s.")
                schedule(RETRY_MS)
            }
            return
        }
        val old = current
        if (old != null && old.sha1.equals(fresh.sha1, ignoreCase = true) && old.url == fresh.url) return
        current = fresh
        log.info("Resource pack sha1 " + fresh.sha1)
        for (id in sink.online()) {
            if (clients.bedrock(id) || fresh.sha1.equals(loadedSha[id], ignoreCase = true)) continue
            send(id, fresh)
        }
    }

    private fun send(player: UUID, pack: Pack) {
        sentSha[player] = pack.sha1
        sink.send(player, pack)
    }

    /** The sha1 of the pack this player's client has loaded here (or arrived with); null when unknown. */
    fun loadedPack(player: UUID): String? = loadedSha[player]

    /** The session hand-off: the server the player comes from says they have this pack loaded. */
    fun packArrived(player: UUID, sha1: String) {
        carried[player] = sha1 to nanoClock.asLong
    }

    /** A login was refused after the hand-off answered: its report must not count for a later login. */
    fun loginRefused(player: UUID) {
        carried.remove(player)
    }

    /** `/pack`: sends the current pack again. False (nothing sent) when no pack is known or the player is on Bedrock. */
    fun resend(player: UUID): Boolean {
        val pack = current ?: return false
        if (clients.bedrock(player)) return false
        manual.add(player)
        send(player, pack)
        return true
    }

    /** A player joined (any thread rules: only injected collaborators are used). */
    fun join(player: UUID) {
        loadedSha.remove(player)
        manual.remove(player)
        val carry = carried.remove(player)
        if (clients.bedrock(player)) return
        if (PackRules.tooOld(clients.protocol(player))) {
            sink.kick(player, "too-old")
            return
        }
        val pack = current
        if (carry != null && fresh(carry.second) && (pack == null || pack.sha1.equals(carry.first, ignoreCase = true))) {
            loadedSha[player] = carry.first // the client kept it across the switch: no second load
            return
        }
        if (pack != null) send(player, pack)
    }

    /** A hand-off report is only trusted shortly: a login refused after it must not let a later login skip the pack. */
    private fun fresh(at: Long): Boolean = nanoClock.asLong - at <= TimeUnit.MILLISECONDS.toNanos(CARRY_TTL_MS)

    /** A player answered the request. Answers about other packs are ignored. */
    fun status(player: UUID, packId: UUID?, status: PlayerResourcePackStatusEvent.Status?) {
        if (PACK_ID != packId) return
        if (status == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) {
            val sha = sentSha[player] ?: current?.sha1
            if (sha != null) loadedSha[player] = sha
        }
        val fromCommand = status != null && status != PlayerResourcePackStatusEvent.Status.ACCEPTED &&
            status != PlayerResourcePackStatusEvent.Status.DOWNLOADED && manual.remove(player)
        when (PackRules.onStatus(status, !loadedSha.containsKey(player))) {
            PackRules.Outcome.KICK_DECLINED -> if (!fromCommand) sink.kick(player, "declined")
            PackRules.Outcome.KICK_FAILED -> sink.kick(player, "failed")
            PackRules.Outcome.LOG_FAILED -> log.warning(
                "Resource pack refresh failed for " + sink.name(player) + " (" + status + "); they keep their current pack.",
            )
            PackRules.Outcome.NONE -> {}
        }
    }

    /** A player left: their next join starts with a join request again. */
    fun quit(player: UUID) {
        loadedSha.remove(player)
        sentSha.remove(player)
        carried.remove(player)
        manual.remove(player)
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onPreLogin(e: AsyncPlayerPreLoginEvent) {
        if (e.loginResult != AsyncPlayerPreLoginEvent.Result.ALLOWED) loginRefused(e.uniqueId)
    }

    @Suppress("DEPRECATION") // PlayerLoginEvent: the last refusal before the join, as in PlayerSessions
    @EventHandler(priority = EventPriority.MONITOR)
    fun onLogin(e: PlayerLoginEvent) {
        if (e.result != PlayerLoginEvent.Result.ALLOWED) loginRefused(e.player.uniqueId)
    }

    @EventHandler
    fun onJoin(e: PlayerJoinEvent) {
        join(e.player.uniqueId)
    }

    @EventHandler
    fun onQuit(e: PlayerQuitEvent) {
        quit(e.player.uniqueId)
    }

    @EventHandler
    fun onStatus(e: PlayerResourcePackStatusEvent) {
        status(e.player.uniqueId, e.id, e.status)
    }

    companion object {
        /** The pack's fixed id; the same on every server, so a new request replaces the old pack. */
        val PACK_ID: UUID = UUID.fromString("5f0d3c8e-6b1a-4a57-9a43-0d6f0c1e7a01")
        const val DEBOUNCE_MS = 10_000L
        const val RETRY_MS = 60_000L

        /** How long a hand-off report of the player's pack is trusted, from the old server's answer to the join here. */
        const val CARRY_TTL_MS = 30_000L

        /** Parses the API answer `{url, sha1, id}`. */
        fun parse(json: JsonElement?): Pack {
            if (json == null || !json.isJsonObject) throw IllegalStateException("no pack in the answer")
            val o = json.asJsonObject
            val url = if (o.has("url") && !o.get("url").isJsonNull) o.get("url").asString else ""
            val sha1 = if (o.has("sha1") && !o.get("sha1").isJsonNull) o.get("sha1").asString else ""
            if (url.isBlank() || sha1.isBlank()) throw IllegalStateException("no pack built yet")
            var id = PACK_ID
            try {
                if (o.has("id") && !o.get("id").isJsonNull) id = UUID.fromString(o.get("id").asString)
            } catch (ignored: IllegalArgumentException) {
                // keep the fixed id
            }
            return Pack(url, sha1, id)
        }

        /** The real thing: wos-api for the pack, Bukkit for the rest. */
        fun create(plugin: WoSSystems): ResourcePackService {
            val fetcher = Fetcher { parse(plugin.core.api.getJson("/v1/server/resourcepack")) }
            val scheduler = Scheduler { task, delayMs ->
                val t = Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, task, maxOf(0L, delayMs / 50))
                Task { t.cancel() }
            }
            val sink = object : Sink {
                // Called off the main thread: Bukkit's player list is a safe snapshot.
                override fun online(): Collection<UUID> = Bukkit.getOnlinePlayers().map { it.uniqueId }

                override fun send(player: UUID, pack: Pack) {
                    Bukkit.getScheduler().runTask(plugin, Runnable {
                        val p = Bukkit.getPlayer(player) ?: return@Runnable
                        val request = ResourcePackRequest.resourcePackRequest()
                            .packs(ResourcePackInfo.resourcePackInfo(pack.id, URI.create(pack.url), pack.sha1))
                            .required(true)
                            .replace(true)
                            .prompt(text(plugin, "prompt"))
                            .build()
                        p.sendResourcePacks(request)
                    })
                }

                override fun kick(player: UUID, key: String) {
                    Bukkit.getScheduler().runTask(plugin, Runnable {
                        Bukkit.getPlayer(player)?.kick(text(plugin, key))
                    })
                }

                override fun name(player: UUID): String = Bukkit.getPlayer(player)?.name ?: player.toString()
            }
            return ResourcePackService(fetcher, scheduler, ClientInfo.reflective(), sink, plugin.logger)
        }

        private fun text(plugin: WoSSystems, key: String): Component {
            val message = plugin.langManager.getMessage("resourcepack", key)
            return LegacyComponentSerializer.legacySection().deserialize(Utils.parseColorCodeString(message))
        }
    }
}
