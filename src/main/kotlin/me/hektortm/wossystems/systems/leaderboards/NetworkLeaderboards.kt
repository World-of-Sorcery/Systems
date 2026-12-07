package me.hektortm.wossystems.systems.leaderboards

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import me.hektortm.wosCore.net.NetworkBus
import me.hektortm.wossystems.WoSSystems
import java.util.concurrent.Executor
import java.util.function.Consumer

/**
 * A leaderboard locked, unlocked, reset or ended on one server, told to the
 * others of its realm on [CHANNEL]. They read the board again; after a
 * reset or an end they first clear the reset data from their online sessions,
 * so a session still holding an old stat can't write it back (the plugin saves
 * stats as absolute values). Without Redis nothing is sent: one server needs nothing.
 *
 * @param clearSource removes a board's source data from this server's sessions (called on the main thread)
 * @param refresh     reads a board again (called on the main thread; it reads off it itself)
 */
class NetworkLeaderboards(
    private val selfId: String,
    private val realm: String,
    private val mainThread: Executor,
    private val clearSource: Consumer<String>,
    private val refresh: Consumer<String>,
) {

    /** Receives other servers' changes. A disabled bus never calls it. Call once at enable. */
    fun register(bus: NetworkBus) {
        bus.subscribe(CHANNEL) { handle(it) }
    }

    /** Called on the bus thread. */
    fun handle(env: Envelope) {
        if (selfId == env.from()) return
        val from: String
        val id: String
        val action: String
        try {
            from = env.body().get("realm").asString
            id = env.body().get("id").asString
            action = env.body().get("action").asString
        } catch (e: RuntimeException) {
            WoSSystems.instanceOrNull()?.logger?.fine("Ignoring a bad leaderboard message from " + env.from() + ": " + e)
            return
        }
        if (realm != from) return
        val clears = action == "reset" || action == "end"
        mainThread.execute {
            if (clears) clearSource.accept(id)
            refresh.accept(id)
        }
    }

    companion object {
        const val CHANNEL = "wos:leaderboard"

        /** Tells the other servers. A no-op without Redis. */
        @JvmStatic
        fun publish(bus: NetworkBus, realm: String, id: String, action: String) {
            if (bus.isEnabled) bus.publish(CHANNEL, body(realm, id, action))
        }

        /** The message body: `{realm, id, action}`. */
        @JvmStatic
        fun body(realm: String, id: String, action: String): JsonObject {
            val o = JsonObject()
            o.addProperty("realm", realm)
            o.addProperty("id", id)
            o.addProperty("action", action)
            return o
        }
    }
}
