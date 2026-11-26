package me.hektortm.wossystems.player

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.function.LongSupplier
import java.util.logging.Logger

/** The lease routes of wos-api, as [Handoff] uses them. */
interface Leases {
    /**
     * Takes the lease. Returns `""` when this server holds it now, the holder's
     * server id when another live server holds it (`null` if the holder is unknown).
     * Throws on any other outcome (the caller retries).
     */
    @Throws(Exception::class)
    fun take(uuid: UUID): String?

    /** Releases the lease (a no-op on the API side when this server does not hold it). */
    @Throws(Exception::class)
    fun release(uuid: UUID)
}

/** `POST/DELETE /v1/players/{uuid}/lease`; the realm comes from the server's token. */
class ApiLeases(private val api: WosApi, private val log: Logger, private val nanoClock: LongSupplier) : Leases {
    private val lastNoRouteWarn = AtomicLong(Long.MIN_VALUE)

    @Throws(ApiException::class)
    override fun take(uuid: UUID): String? =
        try {
            api.send("POST", "/v1/players/$uuid/lease", null)
            ""
        } catch (e: ApiException) {
            if (e.status() == 404 || e.status() == 405) {
                // An API from before the lease routes: nothing to hand off, load as before.
                warnNoRoute(e.status())
                ""
            } else if (e.status() != 409) {
                throw e
            } else {
                holderOf(e)
            }
        }

    private fun warnNoRoute(status: Int) {
        val now = nanoClock.asLong
        val last = lastNoRouteWarn.get()
        if (last != Long.MIN_VALUE && now - last < WARN_EVERY_NANOS) return
        if (!lastNoRouteWarn.compareAndSet(last, now)) return
        log.warning(
            "[Handoff] wos-api has no lease route ($status): the session hand-off is OFF, " +
                "players load without waiting for the server they come from",
        )
    }

    @Throws(ApiException::class)
    override fun release(uuid: UUID) {
        api.send("DELETE", "/v1/players/$uuid/lease", null)
    }

    companion object {
        private val WARN_EVERY_NANOS = TimeUnit.MINUTES.toNanos(1)

        /**
         * The holder's server id from a 409: the body's `held_by`. Fallback for an answer
         * without it: the API's message "the player is held by server <id>", which WosApi
         * appends as " (<message>)". Null when it can't be read.
         */
        @JvmStatic
        fun holderOf(e: ApiException): String? {
            if ("lease_held" != e.code()) return null
            val fromBody = e.field("held_by").map { it.trim { c -> c <= ' ' } }.orElse("")
            if (fromBody.isNotEmpty()) return fromBody
            val msg = e.message
            val marker = "held by server "
            val at = msg?.lastIndexOf(marker) ?: -1
            if (at < 0) return null
            var rest = msg!!.substring(at + marker.length)
            if (rest.endsWith(")")) rest = rest.substring(0, rest.length - 1)
            rest = rest.trim { it <= ' ' }
            return rest.ifEmpty { null }
        }
    }
}
