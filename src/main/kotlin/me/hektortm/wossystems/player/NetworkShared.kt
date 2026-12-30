package me.hektortm.wossystems.player

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import me.hektortm.wosCore.net.NetworkBus

/**
 * A `global_` unlockable or cooldown changed on one server, told to the others of its realm on
 * [CHANNEL]: they read [SharedState] again. Without Redis nothing is sent (the regular read
 * brings the change a few seconds later).
 */
class NetworkShared(private val selfId: String, private val realm: String, private val refresh: () -> Unit) {

    /** Receives other servers' changes. A disabled bus never calls it. Call once at enable. */
    fun register(bus: NetworkBus) {
        bus.subscribe(CHANNEL) { handle(it) }
    }

    /** Called on the bus thread. */
    fun handle(env: Envelope) {
        if (selfId == env.from()) return
        val from = env.body().get("realm")
        if (from != null && from.isJsonPrimitive && from.asString == realm) refresh()
    }

    fun publish(bus: NetworkBus) {
        if (bus.isEnabled) bus.publish(CHANNEL, JsonObject().also { it.addProperty("realm", realm) })
    }

    companion object {
        const val CHANNEL = "wos:shared"
    }
}
