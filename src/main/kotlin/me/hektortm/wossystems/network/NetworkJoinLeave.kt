package me.hektortm.wossystems.network

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import me.hektortm.wosCore.net.NetworkBus
import me.hektortm.wosCore.presence.NetworkOnline
import me.hektortm.wosCore.presence.NetworkPresenceRules
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.function.BiConsumer
import java.util.function.Consumer
import java.util.function.Supplier
import java.util.logging.Logger

/**
 * "joined" and "left" lines for the whole network, only when a player enters or leaves it, not on a
 * switch between servers ([NetworkPresenceRules]). Messages on [CHANNEL] are
 * `{uuid, name, event: "join"|"quit", announce, new}`: every join goes out at once without a line
 * ([arrived]: the server the player came from must not say "left"), a network join again with
 * `announce` once the online list is known, and a network leave as "quit". The other servers show
 * the announced lines.
 *
 * Only used while the Redis bus is on; without it the join line is the one set on the event,
 * as before (`JoinListener`). [NetworkJoinLeaveListener] feeds it from Bukkit's events.
 *
 * @param selfId     this server's id; its own messages are skipped
 * @param mainThread runs a task on the main server thread
 * @param publish    publishes on the bus (channel, body)
 * @param broadcast  shows a line to everyone on this server (called on the main thread)
 * @param clock      the time now
 */
class NetworkJoinLeave(
    private val selfId: String,
    private val mainThread: Executor,
    private val publish: BiConsumer<String, JsonObject>,
    private val broadcast: Consumer<String>,
    private val clock: Supplier<Instant>,
) {
    /** When another server last said a player joined it. */
    private val joinedElsewhere: MutableMap<UUID, Instant> = ConcurrentHashMap()

    /** Receives other servers' joins and leaves. Call once at enable. */
    fun register(bus: NetworkBus) {
        bus.subscribe(CHANNEL) { handle(it) }
    }

    /**
     * Main thread, when this server accepts a player's login and again when they join: tells the server
     * they may have come from not to say "left" (no line anywhere). The "joined" line follows from [joined].
     */
    fun arrived(uuid: UUID, name: String) {
        publish.accept(CHANNEL, body(uuid, name, "join", false, false))
    }

    /**
     * Main thread, once the network's list asked for at login is known (`online`; null when
     * wos-api did not answer). Says "joined" everywhere when that list, asked for before the join at
     * `joinedAt`, does not have them on another server. A later list or none: no line
     * ([NetworkPresenceRules.isNetworkJoin]).
     */
    fun joined(uuid: UUID, name: String, isNew: Boolean, online: NetworkOnline.Snapshot?, joinedAt: Instant) {
        if (!NetworkPresenceRules.isNetworkJoin(uuid, selfId, online, joinedAt)) return
        publish.accept(CHANNEL, body(uuid, name, "join", true, isNew))
        broadcast.accept(joinLine(name, isNew))
    }

    /**
     * Main thread, [NetworkPresenceRules.QUIT_DELAY] after a player quit this server at
     * `quitAt`: says "left" everywhere unless they joined another server (or this one) meanwhile.
     */
    fun quitSettled(uuid: UUID, name: String, quitAt: Instant, backHere: Boolean) {
        if (!NetworkPresenceRules.isNetworkQuit(quitAt, joinedElsewhere[uuid], backHere)) return
        publish.accept(CHANNEL, body(uuid, name, "quit", true, false))
        broadcast.accept(leaveLine(name))
    }

    /** Called on the bus thread. */
    fun handle(env: Envelope) {
        if (selfId == env.from()) return
        val uuid: UUID
        val name: String
        val event: String
        val announce: Boolean
        val isNew: Boolean
        try {
            val b = env.body()
            uuid = UUID.fromString(b.get("uuid").asString)
            name = b.get("name").asString
            event = b.get("event").asString
            announce = b.has("announce") && b.get("announce").asBoolean
            isNew = b.has("new") && b.get("new").asBoolean
        } catch (e: RuntimeException) {
            Logger.getLogger("WoSSystems").fine("Ignoring a bad presence message from " + env.from() + ": " + e)
            return
        }
        when (event) {
            "join" -> {
                val now = clock.get()
                joinedElsewhere.values.removeIf { it.isBefore(now.minus(KEEP_JOINS)) }
                joinedElsewhere[uuid] = now
                if (announce) mainThread.execute { broadcast.accept(joinLine(name, isNew)) }
            }
            "quit" -> mainThread.execute { broadcast.accept(leaveLine(name)) }
            else -> {}
        }
    }

    companion object {
        /** The bus channel joins and leaves travel on. */
        const val CHANNEL = "wos:presence"

        /** Remote joins older than this are of no use for a quit decision and are dropped. */
        private val KEEP_JOINS: Duration = Duration.ofMinutes(1)

        /** The line for a join; the look of the old join message. */
        @JvmStatic
        fun joinLine(name: String, isNew: Boolean): String = (if (isNew) "§7(New) " else "") + "§x§7§a§9§9§7§2§o" + name + " joined"

        /** The line for a leave, in the same look. */
        @JvmStatic
        fun leaveLine(name: String): String = "§x§7§a§9§9§7§2§o$name left"

        /** The message body. */
        @JvmStatic
        fun body(uuid: UUID, name: String, event: String, announce: Boolean, isNew: Boolean): JsonObject {
            val o = JsonObject()
            o.addProperty("uuid", uuid.toString())
            o.addProperty("name", name)
            o.addProperty("event", event)
            o.addProperty("announce", announce)
            o.addProperty("new", isNew)
            return o
        }
    }
}
