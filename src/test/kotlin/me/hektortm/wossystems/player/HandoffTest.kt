package me.hektortm.wossystems.player

import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.database.AsyncWriteQueue
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.ArrayDeque
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Function
import java.util.logging.Logger

class HandoffTest {

    /** Shared, ordered log of what reached "the API": writes and lease calls. */
    private val calls: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val frozen = FrozenPlayers(LOG)
    private val clock = FakeClock()
    private val leases = FakeLeases()
    private val bus = FakeBus()
    private val sessions: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    private val worker: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()

    @AfterEach
    fun stop() {
        worker.shutdownNow()
    }

    /** What the "leaving save" does (in game: temp unlockables removed, quest runs saved). */
    private var leavingSave: (UUID) -> CompletableFuture<Void> = { CompletableFuture.completedFuture(null) }

    private fun handoff(): Handoff =
        Handoff(
            leases, bus, frozen, { AsyncWriteQueue.barrier() }, { sessions.contains(it) },
            { leavingSave(it) }, worker, { clock.nanos() }, { clock.sleep(it) }, LOG,
        )

    private fun handoff(reclaims: ReclaimScheduler): Handoff =
        Handoff(
            leases, bus, frozen, { AsyncWriteQueue.barrier() }, { sessions.contains(it) },
            { leavingSave(it) }, worker, reclaims, { clock.nanos() }, { clock.sleep(it) }, LOG,
        )

    private fun writer(gate: CountDownLatch?): ApiWriter =
        ApiWriter({ method, path, _, _ ->
            gate?.await(5, TimeUnit.SECONDS)
            calls.add("$method $path")
            null
        }, LOG, frozen)

    // ── old server: release ──

    @Test
    fun writesBeforeReleaseAreFlushed() {
        sessions.add(PLAYER)
        val h = handoff()
        h.register()
        val slowWrite = CountDownLatch(1)
        writer(slowWrite).put("/v1/players/$PLAYER/stats/kills", mapOf("value" to 3))

        val reply = bus.handler(Handoff.RELEASE).apply(releaseBody(PLAYER))
        // The answer comes from the bus handler at once (not blocking the dispatcher) but
        // completes only after the queued write: the write is still held by the gate.
        Thread.sleep(200)
        assertThat(reply).isNotDone()
        assertThat(calls).doesNotContain("DELETE lease $PLAYER")

        slowWrite.countDown()
        val answer = reply.get(5, TimeUnit.SECONDS)
        assertThat(answer.get("ok").asBoolean).isTrue()
        assertThat(calls).containsExactly(
            "PUT /v1/players/$PLAYER/stats/kills",
            "DELETE lease $PLAYER",
        )
    }

    @Test
    fun frozenSessionDropsWrites() {
        val w = writer(null)
        frozen.freeze(PLAYER)

        w.put("/v1/players/$PLAYER/stats/kills", mapOf("value" to 1))
        w.delete("/v1/players/$PLAYER/unlockables?temp=true")
        w.postOnce("/v1/economy/transactions", ApiWriter.body("uuid", PLAYER.toString(), "currency", "gold", "delta", 5))
        w.postOnce("/v1/economy/transfers", ApiWriter.body("from", OTHER.toString(), "to", PLAYER.toString(), "amount", 5))
        w.put("/v1/players/$OTHER/stats/kills", mapOf("value" to 2)) // another player: still written
        w.put("/v1/server/globalstats/kills", mapOf("value" to 9)) // not a player write
        AsyncWriteQueue.barrier().get(5, TimeUnit.SECONDS)

        // Economy deltas pass (idempotent, cannot overwrite; dropping them loses currency).
        assertThat(calls).containsExactly(
            "POST /v1/economy/transactions",
            "POST /v1/economy/transfers",
            "PUT /v1/players/$OTHER/stats/kills",
            "PUT /v1/server/globalstats/kills",
        )

        frozen.unfreeze(PLAYER) // the session is loaded here again
        w.put("/v1/players/$PLAYER/stats/kills", mapOf("value" to 1))
        AsyncWriteQueue.barrier().get(5, TimeUnit.SECONDS)
        assertThat(calls).contains("PUT /v1/players/$PLAYER/stats/kills")
    }

    @Test
    fun releaseRunsLeavingSaveBeforeFreeze() {
        sessions.add(PLAYER)
        val w = writer(null)
        leavingSave = { uuid ->
            w.delete("/v1/players/$uuid/unlockables?temp=true") // quit's temp removal
            w.put("/v1/players/$uuid/quests/intro", mapOf("status" to "running")) // quest save
            CompletableFuture.completedFuture(null)
        }
        val h = handoff()
        h.register()

        val answer = bus.handler(Handoff.RELEASE).apply(releaseBody(PLAYER)).get(5, TimeUnit.SECONDS)
        assertThat(answer.get("ok").asBoolean).isTrue()
        assertThat(calls).containsExactly(
            "DELETE /v1/players/$PLAYER/unlockables?temp=true",
            "PUT /v1/players/$PLAYER/quests/intro",
            "DELETE lease $PLAYER",
        )
        assertThat(h.wasLeavingSaved(PLAYER)).isTrue() // the real quit skips these writes
        assertThat(frozen.isFrozen(PLAYER)).isTrue()
    }

    @Test
    fun freezeEndsWhenPlayerLeaves() {
        sessions.add(PLAYER)
        val h = handoff()
        h.register()
        bus.handler(Handoff.RELEASE).apply(releaseBody(PLAYER)).get(5, TimeUnit.SECONDS)
        assertThat(frozen.isFrozen(PLAYER)).isTrue()

        sessions.remove(PLAYER)
        h.playerLeft(PLAYER).get(5, TimeUnit.SECONDS)
        assertThat(frozen.isFrozen(PLAYER)).isFalse()
        assertThat(h.wasLeavingSaved(PLAYER)).isFalse()

        // e.g. a nickname set for the (now offline) player later is written again
        writer(null).put("/v1/players/$PLAYER/nickname", mapOf("nickname" to "x"))
        AsyncWriteQueue.barrier().get(5, TimeUnit.SECONDS)
        assertThat(calls).contains("PUT /v1/players/$PLAYER/nickname")
    }

    @Test
    fun failedReleaseUnfreezes() {
        sessions.add(PLAYER)
        leases.failRelease = true
        val h = handoff()
        h.register()
        val answer = bus.handler(Handoff.RELEASE).apply(releaseBody(PLAYER)).get(5, TimeUnit.SECONDS)
        assertThat(answer.get("ok").asBoolean).isFalse()
        assertThat(frozen.isFrozen(PLAYER)).isFalse() // still our lease: writes go on
        // The leaving save ran, but the player stays ours: the real quit must run those writes again.
        assertThat(h.wasLeavingSaved(PLAYER)).isFalse()
    }

    @Test
    fun reclaimKeepsTryingWhileFrozenAndOnline() {
        sessions.add(PLAYER)
        leases.always("server-b") // the other server holds it (its login is still going on)
        val scheduler = FakeScheduler()
        val h = handoff(scheduler)
        h.register()
        val answer = bus.handler(Handoff.RELEASE).apply(releaseBody(PLAYER)).get(5, TimeUnit.SECONDS)
        assertThat(answer.get("ok").asBoolean).isTrue()

        // Far more than the old limit of 10 tries: still trying every 3 s while the player is here and frozen.
        for (i in 0 until 25) {
            assertThat(scheduler.delays).`as`("try %d is scheduled", i).hasSize(i + 1)
            assertThat(scheduler.delays[i]).isEqualTo(Handoff.RECLAIM_EVERY_MS)
            scheduler.runNext()
            assertThat(frozen.isFrozen(PLAYER)).isTrue()
        }

        leases.script("") // the other server's login failed and released: the take succeeds
        scheduler.runNext()
        assertThat(frozen.isFrozen(PLAYER)).isFalse()
        assertThat(h.wasLeavingSaved(PLAYER)).isFalse()
        assertThat(scheduler.pending()).isZero() // stops after taking it back
    }

    @Test
    fun reclaimStopsWhenThePlayerLeaves() {
        sessions.add(PLAYER)
        leases.always("server-b")
        val scheduler = FakeScheduler()
        val h = handoff(scheduler)
        h.register()
        bus.handler(Handoff.RELEASE).apply(releaseBody(PLAYER)).get(5, TimeUnit.SECONDS)
        scheduler.runNext()
        assertThat(scheduler.pending()).isEqualTo(1)

        sessions.remove(PLAYER) // the switch went through: the player is on server-b now
        val takes = leases.takes()
        scheduler.runNext()
        assertThat(scheduler.pending()).isZero()
        assertThat(leases.takes()).isEqualTo(takes) // no take for a player who left
    }

    // ── the resource pack rides along ──

    @Test
    fun releaseAnswerCarriesThePack() {
        sessions.add(PLAYER)
        val h = handoff()
        h.register()
        h.usePackCarry({ if (it == PLAYER) "ab12" else null }, { _, _ -> })
        val answer = bus.handler(Handoff.RELEASE).apply(releaseBody(PLAYER)).get(5, TimeUnit.SECONDS)
        assertThat(answer.get("ok").asBoolean).isTrue()
        assertThat(answer.get(Handoff.PACK).asString).isEqualTo("ab12")
    }

    @Test
    fun releaseAnswerWithoutPackHasNoField() {
        sessions.add(PLAYER)
        val h = handoff()
        h.register()
        val answer = bus.handler(Handoff.RELEASE).apply(releaseBody(PLAYER)).get(5, TimeUnit.SECONDS)
        assertThat(answer.get("ok").asBoolean).isTrue()
        assertThat(answer.has(Handoff.PACK)).isFalse()
    }

    @Test
    fun aSwitchIsToldApartFromANewVisit() {
        leases.script("live", "", "live", "")
        var online = true
        bus.answer = { _, _ ->
            CompletableFuture.completedFuture(JsonObject().also { it.addProperty("ok", true); it.addProperty(Handoff.ONLINE, online) })
        }
        val h = handoff()
        assertThat(h.acquire(PLAYER, "Steve")).isTrue()
        assertThat(h.switchedHere(PLAYER)).isTrue()

        // The other server only had an old lease of theirs.
        online = false
        assertThat(h.acquire(PLAYER, "Steve")).isTrue()
        assertThat(h.switchedHere(PLAYER)).isFalse()
    }

    @Test
    fun arrivedPackIsHandedToTheReceiver() {
        leases.script("server-a", "")
        bus.answer = { _, _ ->
            val ok = JsonObject()
            ok.addProperty("ok", true)
            ok.addProperty(Handoff.PACK, "ab12")
            CompletableFuture.completedFuture(ok)
        }
        val arrived = ArrayList<Pair<UUID, String>>()
        val h = handoff()
        h.usePackCarry({ null }, { uuid, sha -> arrived.add(uuid to sha) })
        assertThat(h.acquire(PLAYER, "Steve")).isTrue()
        assertThat(arrived).containsExactly(PLAYER to "ab12")
    }

    @Test
    fun noAnswerHandsNothingOver() {
        leases.script("")
        val arrived = ArrayList<Pair<UUID, String>>()
        val h = handoff()
        h.usePackCarry({ "ab12" }, { uuid, sha -> arrived.add(uuid to sha) })
        assertThat(h.acquire(PLAYER, "Steve")).isTrue()
        assertThat(arrived).isEmpty()
    }

    @Test
    fun releaseWithoutSessionStillReleases() {
        val h = handoff()
        h.register()
        val answer = bus.handler(Handoff.RELEASE).apply(releaseBody(PLAYER)).get(5, TimeUnit.SECONDS)
        assertThat(answer.get("ok").asBoolean).isTrue()
        assertThat(calls).containsExactly("DELETE lease $PLAYER")
        assertThat(frozen.isFrozen(PLAYER)).isFalse() // nobody here to freeze: nothing would ever unfreeze it
    }

    @Test
    fun generationIsReadWithoutWaitingForATake() {
        val inTake = CountDownLatch(1)
        val finishTake = CountDownLatch(1)
        val h = Handoff(
            object : Leases {
                override fun take(uuid: UUID): String {
                    inTake.countDown()
                    finishTake.await(5, TimeUnit.SECONDS) // a slow POST
                    return ""
                }

                override fun release(uuid: UUID) {}
            },
            bus, frozen, { AsyncWriteQueue.barrier() }, { sessions.contains(it) }, { CompletableFuture.completedFuture(null) },
            worker, { clock.nanos() }, { clock.sleep(it) }, LOG,
        )
        val login = Thread { h.acquire(PLAYER, "Steve") }
        login.start()
        assertThat(inTake.await(5, TimeUnit.SECONDS)).isTrue()
        val read = CompletableFuture.supplyAsync { h.generation(PLAYER) }
        assertThat(read.get(1, TimeUnit.SECONDS)).isEqualTo(1L) // the main thread never waits on the network
        finishTake.countDown()
        login.join(5000)
    }

    @Test
    fun quitReleaseSkipsWhenTakenAgain() {
        val h = handoff()
        leases.script("")
        val genAtQuit = h.generation(PLAYER)
        assertThat(h.acquire(PLAYER, "Steve")).isTrue() // came back before the quit's release ran
        h.releaseAfterQuit(PLAYER, genAtQuit).get(5, TimeUnit.SECONDS)
        assertThat(calls).containsExactly("POST lease $PLAYER")

        h.releaseAfterQuit(PLAYER, h.generation(PLAYER)).get(5, TimeUnit.SECONDS)
        assertThat(calls).containsExactly("POST lease $PLAYER", "DELETE lease $PLAYER")
    }

    // ── new server: acquire ──

    @Test
    fun noHolderLoadsAtOnce() {
        leases.script("")
        assertThat(handoff().acquire(PLAYER, "Steve")).isTrue()
        assertThat(bus.requests).isEmpty()
        assertThat(clock.sleeps).isEmpty()
        assertThat(calls).containsExactly("POST lease $PLAYER")
    }

    @Test
    fun holderReleasesThenLoginProceeds() {
        leases.script("server-a", "")
        bus.answer = { to, body ->
            calls.add("ask " + to + " " + body.get("uuid").asString)
            val ok = JsonObject()
            ok.addProperty("ok", true)
            CompletableFuture.completedFuture(ok)
        }
        assertThat(handoff().acquire(PLAYER, "Steve")).isTrue()
        assertThat(calls).containsExactly("POST lease $PLAYER", "ask server-a $PLAYER", "POST lease $PLAYER")
        assertThat(bus.timeouts).containsExactly(Handoff.REQUEST_TIMEOUT)
    }

    @Test
    fun timeoutRefusesLogin() {
        leases.always("server-a")
        bus.answer = { _, _ ->
            clock.advance(Handoff.REQUEST_TIMEOUT.toMillis()) // the holder never answers
            CompletableFuture.failedFuture(TimeoutException())
        }
        assertThat(handoff().acquire(PLAYER, "Steve")).isFalse()
        assertThat(bus.requests).containsExactly("server-a") // asked once, then only retried
        assertThat(clock.elapsedMs()).isBetween(Handoff.BUDGET.toMillis(), Handoff.BUDGET.toMillis() + Handoff.RETRY_MS)
    }

    @Test
    fun busDisabledRetriesUntilHolderQuits() {
        bus.enabled = false
        leases.script("server-a", "server-a", "server-a", "")
        assertThat(handoff().acquire(PLAYER, "Steve")).isTrue()
        assertThat(bus.requests).isEmpty()
        assertThat(clock.sleeps).containsExactly(Handoff.RETRY_MS, Handoff.RETRY_MS, Handoff.RETRY_MS)
    }

    @Test
    fun nonConflictStatusIsRetried() {
        leases.script(ApiException(500, "internal", "lost race"), ApiException(0, "unreachable", "down"), "")
        assertThat(handoff().acquire(PLAYER, "Steve")).isTrue()
        assertThat(bus.requests).isEmpty()
        assertThat(clock.sleeps).hasSize(2)
    }

    @Test
    fun holderIsReadFromTheConflictMessage() {
        val conflict = ApiException(
            409, "lease_held",
            "POST /v1/players/$PLAYER/lease -> 409 (the player is held by server hub-1)",
        )
        assertThat(ApiLeases.holderOf(conflict)).isEqualTo("hub-1")
        assertThat(ApiLeases.holderOf(ApiException(409, "http_409", "x"))).isNull()
    }

    @Test
    fun holderIsReadFromTheBody() {
        val body = JsonObject()
        body.addProperty("held_by", "hub-2")
        // The body's held_by wins; the message is only a fallback for answers without it.
        val conflict = ApiException(
            409, "lease_held",
            "POST /v1/players/$PLAYER/lease -> 409 (the player is held by server old-text)", body,
        )
        assertThat(ApiLeases.holderOf(conflict)).isEqualTo("hub-2")

        val blank = JsonObject()
        blank.addProperty("held_by", " ")
        assertThat(
            ApiLeases.holderOf(ApiException(409, "lease_held", "x -> 409 (the player is held by server hub-1)", blank)),
        ).isEqualTo("hub-1")
    }

    // ── fakes ──

    private class FakeClock {
        private val nanos = AtomicLong(1_000_000_000L)
        private val start = nanos.get()
        val sleeps: MutableList<Long> = Collections.synchronizedList(ArrayList())

        fun nanos(): Long = nanos.get()

        fun sleep(ms: Long) {
            sleeps.add(ms)
            advance(ms)
        }

        fun advance(ms: Long) {
            nanos.addAndGet(TimeUnit.MILLISECONDS.toNanos(ms))
        }

        fun elapsedMs(): Long = TimeUnit.NANOSECONDS.toMillis(nanos.get() - start)
    }

    private inner class FakeLeases : Leases {
        private val script = ArrayDeque<Any>()
        private var always: Any? = null
        private var takes = 0

        @Volatile
        var failRelease = false

        fun script(vararg outcomes: Any) {
            script.addAll(outcomes)
        }

        fun always(outcome: Any?) {
            always = outcome
        }

        @Synchronized
        fun takes(): Int = takes

        @Synchronized
        override fun take(uuid: UUID): String? {
            takes++
            calls.add("POST lease $uuid")
            val next = if (script.isEmpty()) always else script.poll()
            if (next is Exception) throw next
            return next as String?
        }

        override fun release(uuid: UUID) {
            if (failRelease) throw ApiException(0, "unreachable", "down")
            calls.add("DELETE lease $uuid")
        }
    }

    /** Holds the scheduled reclaim tries; the test runs them one by one (no real 3 s waits). */
    private class FakeScheduler : ReclaimScheduler {
        private val tasks = ArrayDeque<Runnable>()
        val delays: MutableList<Long> = ArrayList()

        @Synchronized
        override fun schedule(task: Runnable, delayMs: Long) {
            tasks.add(task)
            delays.add(delayMs)
        }

        @Synchronized
        fun pending(): Int = tasks.size

        fun runNext() {
            val next = synchronized(this) { tasks.poll() }
            assertThat(next).`as`("a scheduled reclaim").isNotNull()
            next.run()
        }
    }

    private class FakeBus : HandoffBus {
        var enabled = true
        var answer: (String, JsonObject) -> CompletableFuture<JsonObject> =
            { _, _ -> CompletableFuture.failedFuture(IllegalStateException("no answer")) }
        val requests: MutableList<String> = ArrayList()
        val timeouts: MutableList<Duration> = ArrayList()
        private val handlers: MutableMap<String, Function<JsonObject, CompletableFuture<JsonObject>>> = ConcurrentHashMap()

        fun handler(type: String): Function<JsonObject, CompletableFuture<JsonObject>> = handlers[type]!!

        override fun isEnabled(): Boolean = enabled

        override fun request(toServer: String, type: String, body: JsonObject, timeout: Duration): CompletableFuture<JsonObject> {
            requests.add(toServer)
            timeouts.add(timeout)
            return answer(toServer, body)
        }

        override fun onRequest(type: String, handler: Function<JsonObject, CompletableFuture<JsonObject>>) {
            handlers[type] = handler
        }
    }

    private companion object {
        val PLAYER: UUID = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e")
        val OTHER: UUID = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7")
        val LOG: Logger = Logger.getLogger("HandoffTest")

        fun releaseBody(uuid: UUID): JsonObject {
            val o = JsonObject()
            o.addProperty("uuid", uuid.toString())
            return o
        }
    }
}
