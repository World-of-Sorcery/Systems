package me.hektortm.wossystems.player

import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wosCore.net.NetworkBus
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Function
import java.util.function.LongSupplier
import java.util.function.Predicate
import java.util.function.Supplier
import java.util.logging.Logger

/**
 * The safe hand-off of a player's session between servers that share player data.
 *
 * With Velocity, when a player moves from server A to server B, B's login happens
 * **before** A sees the quit. wos-api keeps one lease per (player, realm): B takes it
 * before loading the session ([acquire]). If A still holds it, B asks A over the
 * Redis bus ([RELEASE]). A runs the player's "leaving" save on its main thread (the
 * writes its quit would make), freezes the player (later writes are dropped), waits until every
 * queued write has reached the API (`AsyncWriteQueue.barrier()`), releases the lease and
 * answers. B then takes the lease and loads data that is complete.
 *
 * Without the bus (no Redis) B only retries taking the lease for up to [BUDGET]:
 * the holder may quit normally in that time ([playerLeft]). After the budget the
 * login is refused rather than loading data that may still change.
 *
 * No lock is ever held across an HTTP call. Everything Bukkit-specific stays in
 * [PlayerSessions]; this class gets the lease calls, the bus, the write barrier, the
 * leaving save, the clock and the sleeper injected so it can be tested.
 *
 * @param leavingSave runs the writes a quit would make for that player (on the main thread in
 *                    production) and completes when they are queued
 * @param reclaims    runs the reclaim tries later (tests run them by hand)
 */
class Handoff(
    private val leases: Leases,
    private val bus: Bus,
    private val frozen: FrozenPlayers,
    private val barrier: Supplier<CompletableFuture<Void>>,
    private val hasSession: Predicate<UUID>,
    private val leavingSave: Function<UUID, CompletableFuture<Void>>,
    private val worker: ScheduledExecutorService,
    private val reclaims: Scheduler,
    private val nanoClock: LongSupplier,
    private val sleeper: Sleeper,
    private val log: Logger,
) {

    /** The lease routes of wos-api. */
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

    /** The part of the Redis bus the hand-off uses. */
    interface Bus {
        fun isEnabled(): Boolean

        fun request(toServer: String, type: String, body: JsonObject, timeout: Duration): CompletableFuture<JsonObject>

        fun onRequest(type: String, handler: Function<JsonObject, CompletableFuture<JsonObject>>)

        companion object {
            @JvmStatic
            fun of(bus: NetworkBus): Bus = object : Bus {
                override fun isEnabled(): Boolean = bus.isEnabled

                override fun request(toServer: String, type: String, body: JsonObject, timeout: Duration): CompletableFuture<JsonObject> =
                    bus.request(toServer, type, body, timeout)

                override fun onRequest(type: String, handler: Function<JsonObject, CompletableFuture<JsonObject>>) {
                    bus.onRequest(type, handler)
                }
            }
        }
    }

    fun interface Sleeper {
        @Throws(InterruptedException::class)
        fun sleep(millis: Long)
    }

    /** Runs a task later (the reclaim tries); production uses the worker pool. */
    fun interface Scheduler {
        fun schedule(task: Runnable, delayMs: Long)
    }

    /** Per player: bumped whenever this server starts taking the lease (a quit's release must not drop it). */
    private val generations: MutableMap<UUID, AtomicLong> = ConcurrentHashMap()

    /** Players whose quit-time writes already ran because another server took them over. */
    private val leavingSaved: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    /** The production constructor: the reclaim tries run on the worker pool. */
    constructor(
        leases: Leases,
        bus: Bus,
        frozen: FrozenPlayers,
        barrier: Supplier<CompletableFuture<Void>>,
        hasSession: Predicate<UUID>,
        leavingSave: Function<UUID, CompletableFuture<Void>>,
        worker: ScheduledExecutorService,
        nanoClock: LongSupplier,
        sleeper: Sleeper,
        log: Logger,
    ) : this(
        leases, bus, frozen, barrier, hasSession, leavingSave, worker,
        Scheduler { task, delayMs -> worker.schedule(task, delayMs, TimeUnit.MILLISECONDS) },
        nanoClock, sleeper, log,
    )

    /** Answers other servers' release requests. Call once at enable. */
    fun register() {
        bus.onRequest(RELEASE) { onReleaseRequest(it) }
    }

    private fun gen(uuid: UUID): AtomicLong = generations.computeIfAbsent(uuid) { AtomicLong() }

    /** The current lease generation of a player (captured at quit). Lock-free: safe on the main thread. */
    fun generation(uuid: UUID): Long = gen(uuid).get()

    /** True when the quit-time writes of this player already ran for a hand-off (the real quit skips them). */
    fun wasLeavingSaved(uuid: UUID): Boolean = leavingSaved.contains(uuid)

    // ── taking the lease (new server) ────────────────────────────────────────

    /**
     * Takes this player's lease, blocking the calling (async pre-login) thread for at most
     * [BUDGET]. True: this server holds the lease and may load the session. False: the
     * login must be refused.
     */
    fun acquire(uuid: UUID, name: String): Boolean {
        val deadline = nanoClock.asLong + BUDGET.toNanos()
        // Bumped before the first POST: a quit-release of an older generation that runs while we
        // take the lease sees the change and does not leave the lease dropped (see releaseAfterQuit).
        gen(uuid).incrementAndGet()
        var asked: String? = null
        while (true) {
            var holder: String?
            try {
                holder = leases.take(uuid)
                if (holder != null && holder.isEmpty()) {
                    gen(uuid).incrementAndGet()
                    frozen.unfreeze(uuid)
                    leavingSaved.remove(uuid)
                    return true
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            } catch (e: Exception) {
                holder = null
                log.fine("[Handoff] taking the lease of " + name + " failed, retrying: " + e.message)
            }
            val leftMs = TimeUnit.NANOSECONDS.toMillis(deadline - nanoClock.asLong)
            if (leftMs <= 0) {
                log.warning(
                    "[Handoff] " + name + " (" + uuid + ") is still held" +
                        (if (holder == null) "" else " by $holder") + " after " + BUDGET.toSeconds() + " s; login refused",
                )
                return false
            }
            if (holder != null && holder != asked && bus.isEnabled()) {
                asked = holder
                askToRelease(holder, uuid, name, minOf(REQUEST_TIMEOUT.toMillis(), leftMs))
                continue // take again at once: the holder has released (or failed to answer)
            }
            try {
                sleeper.sleep(minOf(RETRY_MS, leftMs))
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
    }

    private fun askToRelease(holder: String, uuid: UUID, name: String, timeoutMs: Long) {
        val body = JsonObject()
        body.addProperty("uuid", uuid.toString())
        try {
            // The bus times the request out itself; the extra margin only guards against a bus that does not.
            val answer: JsonObject? = bus.request(holder, RELEASE, body, Duration.ofMillis(timeoutMs)).get(timeoutMs + 500, TimeUnit.MILLISECONDS)
            if (answer != null && answer.has("ok") && !answer.get("ok").asBoolean) {
                log.info("[Handoff] $holder could not release $name yet; retrying")
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (e: ExecutionException) {
            log.info("[Handoff] " + holder + " did not release " + name + ": " + (e.cause ?: e))
        } catch (e: TimeoutException) {
            log.info("[Handoff] $holder did not release $name: $e")
        }
    }

    // ── giving the lease away (old server) ───────────────────────────────────

    /**
     * Bus handler: another server takes this player over. Never blocks the dispatcher thread.
     * Chain: leaving save (main thread) → freeze → barrier (write thread) → DELETE ([worker]).
     * Answers `{"ok":true}`; when the DELETE fails, unfreezes (this server still holds the
     * lease, so writing is right) and answers `{"ok":false}`. With no session here (an old
     * lease after a crash) it only releases the lease and freezes nothing.
     */
    fun onReleaseRequest(body: JsonObject): CompletableFuture<JsonObject> {
        val uuid = try {
            UUID.fromString(body.get("uuid").asString)
        } catch (e: RuntimeException) {
            return CompletableFuture.failedFuture(IllegalArgumentException("bad uuid in release request"))
        }
        val online = hasSession.test(uuid)
        val saved: CompletableFuture<Void?> = if (online) {
            leavingSave.apply(uuid).handle<Void?> { _, e ->
                if (e != null) log.warning("[Handoff] the leaving save of $uuid failed: $e") else leavingSaved.add(uuid)
                frozen.freeze(uuid) // after the leaving writes were queued: they still go out
                null
            }
        } else {
            CompletableFuture.completedFuture<Void?>(null)
        }
        return saved
            .thenCompose { barrier.get() }
            .thenRunAsync({
                try {
                    leases.release(uuid)
                } catch (e: Exception) {
                    throw CompletionException(e)
                }
            }, worker)
            .handle { _, e ->
                val answer = JsonObject()
                if (e != null) {
                    frozen.unfreeze(uuid)
                    // Still our player: the real quit must run the temp removal and quest save again.
                    leavingSaved.remove(uuid)
                    log.warning("[Handoff] could not release $uuid (writes resume here): $e")
                    answer.addProperty("ok", false)
                    return@handle answer
                }
                if (online) scheduleReclaim(uuid)
                answer.addProperty("ok", true)
                answer
            }
    }

    /**
     * Safety net: the other server's login can still fail after we released (its session load
     * fails, another plugin refuses it), and then Velocity keeps the player here. While the
     * player is still online here and frozen, try to take the lease back every
     * [RECLAIM_EVERY_MS] ms, with no limit: a frozen player whose writes are dropped must
     * not be left so. Stops when the take succeeds (unfreeze), or when the player has left this
     * server or is no longer frozen (then whoever holds the lease holds it rightly).
     */
    private fun scheduleReclaim(uuid: UUID) {
        reclaims.schedule({
            if (!hasSession.test(uuid) || !frozen.isFrozen(uuid)) return@schedule
            try {
                val holder = leases.take(uuid)
                if (holder != null && holder.isEmpty()) {
                    gen(uuid).incrementAndGet()
                    frozen.unfreeze(uuid)
                    leavingSaved.remove(uuid)
                    log.warning("[Handoff] $uuid stayed on this server (the switch failed): lease taken back, writes resume")
                    return@schedule
                }
            } catch (e: Exception) {
                log.fine("[Handoff] reclaim of " + uuid + " failed: " + e.message)
            }
            scheduleReclaim(uuid)
        }, RECLAIM_EVERY_MS)
    }

    /**
     * The player left this server (main thread, after the session was unloaded): the freeze and
     * the leaving mark end here (they only cover "released but still connected"), and the lease
     * is released once every queued write is done.
     */
    fun playerLeft(uuid: UUID): CompletableFuture<Void> {
        val generation = generation(uuid)
        frozen.unfreeze(uuid)
        leavingSaved.remove(uuid)
        return releaseAfterQuit(uuid, generation)
    }

    /**
     * Once every queued write is done, releases the lease — unless this server started taking it
     * again since `generation` (the player came back). No lock across the DELETE: when a
     * take started while we released, the lease is taken back right after.
     */
    fun releaseAfterQuit(uuid: UUID, generation: Long): CompletableFuture<Void> =
        barrier.get().thenRunAsync({
            val g = gen(uuid)
            if (g.get() != generation) return@thenRunAsync
            try {
                leases.release(uuid)
            } catch (e: Exception) {
                log.warning("[Handoff] could not release the lease of " + uuid + ": " + e.message)
                return@thenRunAsync
            }
            if (g.get() != generation) {
                try {
                    leases.take(uuid) // a login here began meanwhile: keep the lease ours
                } catch (e: Exception) {
                    log.warning("[Handoff] could not take back the lease of " + uuid + ": " + e.message)
                }
            }
        }, worker)

    /** Shutdown: releases the leases of every player still here, waiting at most `max`. Call after the write queue is flushed. */
    fun releaseAllNow(uuids: Collection<UUID>, max: Duration) {
        val all = uuids.map { u ->
            CompletableFuture.runAsync({
                try {
                    leases.release(u)
                } catch (e: Exception) {
                    log.warning("[Handoff] could not release the lease of " + u + " at shutdown: " + e.message)
                }
            }, worker)
        }
        try {
            CompletableFuture.allOf(*all.toTypedArray()).get(max.toMillis(), TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (e: ExecutionException) {
            log.warning("[Handoff] not every lease was released at shutdown: $e")
        } catch (e: TimeoutException) {
            log.warning("[Handoff] not every lease was released at shutdown: $e")
        }
    }

    fun shutdown() {
        worker.shutdownNow()
    }

    // ── the real lease routes ────────────────────────────────────────────────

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

    companion object {
        const val RELEASE = "handoff.release"

        @JvmField
        val BUDGET: Duration = Duration.ofSeconds(5)

        @JvmField
        val REQUEST_TIMEOUT: Duration = Duration.ofSeconds(4)
        const val RETRY_MS = 250L

        /** After releasing a player we still have online: how often to try to take them back (for as long as they stay frozen here). */
        const val RECLAIM_EVERY_MS = 3_000L

        /** The production wiring: real lease routes, the Core bus, real time, a small daemon pool. */
        @JvmStatic
        fun create(
            api: WosApi,
            bus: NetworkBus,
            frozen: FrozenPlayers,
            barrier: Supplier<CompletableFuture<Void>>,
            hasSession: Predicate<UUID>,
            leavingSave: Function<UUID, CompletableFuture<Void>>,
            log: Logger,
        ): Handoff {
            val worker = Executors.newScheduledThreadPool(2) { r ->
                val t = Thread(r, "wos-handoff")
                t.isDaemon = true
                t
            }
            return Handoff(
                ApiLeases(api, log) { System.nanoTime() }, Bus.of(bus), frozen, barrier, hasSession,
                leavingSave, worker, { System.nanoTime() }, Sleeper { Thread.sleep(it) }, log,
            )
        }
    }
}
