package me.hektortm.wossystems.player

import com.google.gson.JsonElement
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.database.AsyncWriteQueue
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.function.Consumer
import java.util.logging.Logger

/**
 * Persists game-state changes to wos-api in the background. Writes go through the
 * single-threaded [AsyncWriteQueue], so they reach the API in the order the
 * game made them; a write that fails because the API is briefly unavailable is
 * retried before it is reported.
 *
 * @param frozen players another server took over: their writes are dropped (see
 *               [FrozenPlayers.drops]) — checked when the write is made, so writes
 *               queued before the freeze still go out.
 */
class ApiWriter(private val api: Sender, private val log: Logger, private val frozen: FrozenPlayers) {

    /** One API write (the real one is [WosApi.send]); answers the JSON body, or null for none. */
    fun interface Sender {
        @Throws(Exception::class)
        fun send(method: String, path: String, body: Any?, headers: Map<String, String>): JsonElement?
    }

    constructor(api: WosApi, log: Logger, frozen: FrozenPlayers) :
        this(Sender { method, path, body, headers -> api.send(method, path, body, headers) }, log, frozen)

    fun put(path: String, body: Any?) {
        submit("PUT", path, body, mapOf())
    }

    fun post(path: String, body: Any?) {
        submit("POST", path, body, mapOf())
    }

    fun delete(path: String) {
        submit("DELETE", path, null, mapOf())
    }

    /**
     * POST that must apply exactly once even when retried (economy transactions):
     * one idempotency key is generated here and reused by every attempt.
     */
    fun postOnce(path: String, body: Any?) {
        submit("POST", path, body, mapOf("Idempotency-Key" to UUID.randomUUID().toString()))
    }

    /**
     * POST whose answer the caller needs (a global stat delta answers the new value):
     * `onAnswer` gets the API's JSON answer (null when it had no body) on the write
     * thread, in queue order. Unlike the other writes it is NOT retried: it adds rather than
     * sets, so a retry after a request that did reach the API would count twice. A failure is
     * logged and reported like any failed write.
     */
    fun post(path: String, body: Any?, onAnswer: Consumer<JsonElement?>) {
        if (frozen.drops("POST", path, body)) return
        AsyncWriteQueue.submit {
            val answer = try {
                api.send("POST", path, body, mapOf())
            } catch (e: ApiException) {
                log.severe("[WosApi] write failed: POST " + path + " — " + e.message)
                throw e
            }
            onAnswer.accept(answer)
        }
    }

    /**
     * Runs `task` on the write thread once every write queued before it
     * has been sent: a read that must see those writes (a leaderboard after a
     * new best time) starts from here, not from another thread that could
     * overtake them.
     */
    fun afterWrites(task: Runnable) {
        AsyncWriteQueue.submit { task.run() }
    }

    private fun submit(method: String, path: String, body: Any?, headers: Map<String, String>) {
        if (frozen.drops(method, path, body)) return // another server holds this player now
        AsyncWriteQueue.submit {
            var attempt = 1
            while (true) {
                try {
                    api.send(method, path, body, headers)
                    return@submit
                } catch (e: ApiException) {
                    if (!e.isUnavailable || attempt >= ATTEMPTS) {
                        log.severe("[WosApi] write failed: " + method + " " + path + " — " + e.message)
                        throw e // AsyncWriteQueue reports it to Discord
                    }
                    Thread.sleep(500L * attempt)
                }
                attempt++
            }
        }
    }

    companion object {
        private const val ATTEMPTS = 4

        /** Convenience body: `body("value", 5, "temp", true)` → {"value":5,"temp":true}. */
        @JvmStatic
        fun body(vararg keyValues: Any?): MutableMap<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            var i = 0
            while (i + 1 < keyValues.size) {
                m[keyValues[i] as String] = keyValues[i + 1]
                i += 2
            }
            return m
        }

        /** URL-encodes one path segment (ids may contain spaces, commas, colons…). */
        @JvmStatic
        fun seg(value: Any?): String = URLEncoder.encode(value.toString(), StandardCharsets.UTF_8).replace("+", "%20")
    }
}
