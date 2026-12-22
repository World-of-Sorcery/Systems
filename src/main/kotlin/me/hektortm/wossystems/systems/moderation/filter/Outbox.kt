package me.hektortm.wossystems.systems.moderation.filter

import me.hektortm.wosCore.api.ApiException
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.logging.Logger

/**
 * Sends things to the API in the background and keeps what it could not take, up to `max` (then the oldest goes).
 * Of a key only the newest body counts, and it is never on its way twice. What the API refuses (4xx) is dropped.
 */
class Outbox<T : Any>(private val what: String, private val max: Int, private val log: Logger, private val call: (UUID, T) -> CompletableFuture<*>) {

    private val waiting = LinkedHashMap<UUID, T>() // the ones on their way too, until they arrived
    private val onTheWay = HashSet<UUID>()

    fun put(key: UUID, body: T) {
        synchronized(waiting) {
            waiting[key] = body
            if (waiting.size > max) {
                waiting.keys.firstOrNull { it !in onTheWay && it != key }?.let {
                    waiting.remove(it)
                    log.warning("[Moderation] too many $what waiting for the API: the oldest is lost")
                }
            }
        }
        start(key)
    }

    /** Every few seconds: tries the oldest again; when it gets through, the others follow. */
    fun retry() {
        val next = synchronized(waiting) { waiting.keys.firstOrNull { it !in onTheWay } } ?: return
        start(next)
    }

    private fun start(key: UUID) {
        val body = synchronized(waiting) {
            val body = waiting[key] ?: return
            if (!onTheWay.add(key)) return // its newest body goes out when this one has arrived
            body
        }
        val answer = try {
            call(key, body)
        } catch (e: RuntimeException) { // the scheduler takes nothing while the plugin stops
            CompletableFuture.failedFuture<Unit>(e)
        }
        answer.whenComplete { _, err -> arrived(key, body, err) }
    }

    private fun arrived(key: UUID, body: T, err: Throwable?) {
        val refused = generateSequence(err) { it.cause }.filterIsInstance<ApiException>().firstOrNull()?.takeIf { it.status() in 400..499 }
        val newer = synchronized(waiting) {
            onTheWay.remove(key)
            val newer = waiting[key] !== body
            if (!newer && (err == null || refused != null)) waiting.remove(key)
            newer
        }
        if (refused != null) log.warning("[Moderation] the API refused one of the $what: ${refused.message}")
        when {
            err == null && newer -> start(key)
            err == null -> retry()
        }
    }
}
