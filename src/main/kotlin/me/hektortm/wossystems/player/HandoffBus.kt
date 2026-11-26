package me.hektortm.wossystems.player

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.NetworkBus
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.function.Function

/** The part of the Redis bus the hand-off uses. */
interface HandoffBus {
    fun isEnabled(): Boolean

    fun request(toServer: String, type: String, body: JsonObject, timeout: Duration): CompletableFuture<JsonObject>

    fun onRequest(type: String, handler: Function<JsonObject, CompletableFuture<JsonObject>>)

    companion object {
        @JvmStatic
        fun of(bus: NetworkBus): HandoffBus = object : HandoffBus {
            override fun isEnabled(): Boolean = bus.isEnabled

            override fun request(toServer: String, type: String, body: JsonObject, timeout: Duration): CompletableFuture<JsonObject> =
                bus.request(toServer, type, body, timeout)

            override fun onRequest(type: String, handler: Function<JsonObject, CompletableFuture<JsonObject>>) {
                bus.onRequest(type, handler)
            }
        }
    }
}
