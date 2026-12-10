package me.hektortm.wossystems.systems.resourcepack

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.event.player.PlayerResourcePackStatusEvent.Status
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class ResourcePackServiceTest {

    /** Manual clock: tasks run when advance() passes their time. */
    class FakeScheduler : ResourcePackService.Scheduler {
        var now = 0L
        val pending = ArrayList<Entry>()

        class Entry(val at: Long, val r: Runnable) : ResourcePackService.Task {
            var cancelled = false
            override fun cancel() {
                cancelled = true
            }
        }

        override fun later(task: Runnable, delayMs: Long): ResourcePackService.Task {
            val e = Entry(now + delayMs, task)
            pending.add(e)
            return e
        }

        fun advance(ms: Long) {
            val target = now + ms
            while (true) {
                val next = pending.filter { !it.cancelled && it.at <= target }.minByOrNull { it.at } ?: break
                pending.remove(next)
                now = maxOf(now, next.at)
                next.r.run()
            }
            now = target
        }
    }

    class FakeSink : ResourcePackService.Sink {
        val online = LinkedHashSet<UUID>()
        val sent = ArrayList<UUID>()
        val sentSha = ArrayList<String>()
        val kicks = ArrayList<String>()
        override fun online(): Collection<UUID> = online
        override fun send(player: UUID, pack: ResourcePackService.Pack) {
            sent.add(player)
            sentSha.add(pack.sha1)
        }
        override fun kick(player: UUID, key: String) {
            kicks.add(key)
        }
    }

    private lateinit var sched: FakeScheduler
    private lateinit var sink: FakeSink
    private var fetches = 0
    private var sha = ""
    private var down = false
    private val bedrock = HashSet<UUID>()
    private var protocol = -1
    private var duringFetch: Runnable? = null
    private var nanos = 0L
    private lateinit var service: ResourcePackService

    @BeforeEach
    fun setUp() {
        sched = FakeScheduler()
        sink = FakeSink()
        fetches = 0
        sha = "a".repeat(40)
        down = false
        duringFetch = null
        nanos = 0L
        service = ResourcePackService(
            {
                fetches++
                duringFetch?.run()
                if (down) throw Exception("down")
                ResourcePackService.Pack("https://x/p.zip", sha, ResourcePackService.PACK_ID)
            },
            sched,
            object : ClientInfo {
                override fun protocol(player: UUID): Int = protocol
                override fun bedrock(player: UUID): Boolean = bedrock.contains(player)
            },
            sink,
            nanoClock = { nanos },
        )
    }

    @Test
    fun batchesChangesIntoOneRefresh() {
        service.start()
        sched.advance(0)
        assertThat(fetches).isEqualTo(1)
        repeat(30) {
            service.changed()
            sched.advance(300)
        }
        assertThat(fetches).isEqualTo(1)
        sched.advance(10_000)
        assertThat(fetches).isEqualTo(2)
        sched.advance(60_000)
        assertThat(fetches).isEqualTo(2)
    }

    @Test
    fun sendsOnlyWhenShaChanged() {
        val p = UUID.randomUUID()
        service.start()
        sched.advance(0)
        sink.online.add(p)
        service.changed()
        sched.advance(10_000)
        assertThat(sink.sent).isEmpty() // same sha
        sha = "b".repeat(40)
        service.changed()
        sched.advance(10_000)
        assertThat(sink.sent).containsExactly(p)
    }

    @Test
    fun bedrockIsSkipped() {
        val java = UUID.randomUUID()
        val bed = UUID.randomUUID()
        bedrock.add(bed)
        service.start()
        sched.advance(0)
        service.join(bed)
        service.join(java)
        assertThat(sink.sent).containsExactly(java)
        sink.online.add(java)
        sink.online.add(bed)
        sha = "c".repeat(40)
        service.changed()
        sched.advance(10_000)
        assertThat(sink.sent).containsExactly(java, java)
    }

    @Test
    fun tooOldIsKickedAndNothingSent() {
        protocol = 771
        service.start()
        sched.advance(0)
        service.join(UUID.randomUUID())
        assertThat(sink.kicks).containsExactly("too-old")
        assertThat(sink.sent).isEmpty()
    }

    @Test
    fun retriesEverySixtySecondsUntilKnown() {
        down = true
        service.start()
        sched.advance(0)
        assertThat(fetches).isEqualTo(1)
        val p = UUID.randomUUID()
        service.join(p)
        assertThat(sink.sent).isEmpty()
        sched.advance(60_000)
        assertThat(fetches).isEqualTo(2)
        down = false
        sink.online.add(p)
        sched.advance(60_000)
        assertThat(fetches).isEqualTo(3)
        assertThat(sink.sent).containsExactly(p)
        sched.advance(120_000)
        assertThat(fetches).isEqualTo(3)
    }

    @Test
    fun statusKicks() {
        val p = UUID.randomUUID()
        service.status(p, ResourcePackService.PACK_ID, Status.DECLINED)
        service.status(p, ResourcePackService.PACK_ID, Status.FAILED_DOWNLOAD)
        service.status(p, ResourcePackService.PACK_ID, Status.SUCCESSFULLY_LOADED)
        service.status(p, UUID.randomUUID(), Status.DECLINED)
        assertThat(sink.kicks).containsExactly("declined", "failed")
    }

    @Test
    fun aJoinRequestThatFailsKicks() {
        val p = UUID.randomUUID()
        service.start()
        sched.advance(0)
        service.join(p)
        service.status(p, ResourcePackService.PACK_ID, Status.FAILED_DOWNLOAD)
        assertThat(sink.kicks).containsExactly("failed")
    }

    @Test
    fun aRefreshThatFailsKeepsThePlayer() {
        val p = UUID.randomUUID()
        service.start()
        sched.advance(0)
        service.join(p)
        service.status(p, ResourcePackService.PACK_ID, Status.SUCCESSFULLY_LOADED)
        sink.online.add(p)
        sha = "d".repeat(40)
        service.changed()
        sched.advance(10_000)
        assertThat(sink.sent).containsExactly(p, p)
        for (s in listOf(Status.FAILED_DOWNLOAD, Status.INVALID_URL, Status.FAILED_RELOAD, Status.DISCARDED)) {
            service.status(p, ResourcePackService.PACK_ID, s)
        }
        assertThat(sink.kicks).isEmpty()
        service.status(p, ResourcePackService.PACK_ID, Status.DECLINED)
        assertThat(sink.kicks).containsExactly("declined")
    }

    @Test
    fun aRefreshBeforeTheJoinPackLoadedStillCountsAsTheJoinRequest() {
        val p = UUID.randomUUID()
        service.start()
        sched.advance(0)
        service.join(p)
        sink.online.add(p)
        sha = "e".repeat(40)
        service.changed()
        sched.advance(10_000)
        service.status(p, ResourcePackService.PACK_ID, Status.FAILED_DOWNLOAD)
        assertThat(sink.kicks).containsExactly("failed")
    }

    @Test
    fun aRejoinNeedsTheNewJoinRequestToLoad() {
        val p = UUID.randomUUID()
        service.start()
        sched.advance(0)
        service.join(p)
        service.status(p, ResourcePackService.PACK_ID, Status.SUCCESSFULLY_LOADED)
        service.quit(p)
        service.join(p)
        service.status(p, ResourcePackService.PACK_ID, Status.FAILED_DOWNLOAD)
        assertThat(sink.kicks).containsExactly("failed")
    }

    @Test
    fun aChangeDuringAFailedFetchIsNotPushedBackByTheRetry() {
        down = true
        duringFetch = Runnable { service.changed() }
        service.start()
        sched.advance(0)
        assertThat(fetches).isEqualTo(1)
        duringFetch = null
        down = false
        sched.advance(10_000)
        assertThat(fetches).isEqualTo(2)
        sched.advance(120_000)
        assertThat(fetches).isEqualTo(2)
    }

    // ── carried over from the previous server ──

    private fun known() {
        service.start()
        sched.advance(0)
    }

    @Test
    fun carriedSamePackIsNotSentAgain() {
        val p = UUID.randomUUID()
        known()
        service.packArrived(p, sha)
        service.join(p)
        assertThat(sink.sent).isEmpty()
        assertThat(service.loadedPack(p)).isEqualTo(sha)
    }

    @Test
    fun carriedPackMatchesIgnoringCase() {
        val p = UUID.randomUUID()
        sha = "abcdef".repeat(6) + "abcd"
        known()
        service.packArrived(p, sha.uppercase())
        service.join(p)
        assertThat(sink.sent).isEmpty()
    }

    @Test
    fun carriedOlderPackIsSent() {
        val p = UUID.randomUUID()
        known()
        service.packArrived(p, "b".repeat(40))
        service.join(p)
        assertThat(sink.sent).containsExactly(p)
        assertThat(sink.sentSha).containsExactly(sha)
    }

    @Test
    fun staleCarryIsIgnored() {
        val p = UUID.randomUUID()
        known()
        service.packArrived(p, sha)
        nanos += (ResourcePackService.CARRY_TTL_MS + 1) * 1_000_000
        service.join(p)
        assertThat(sink.sent).containsExactly(p)
    }

    @Test
    fun carryIsUsedOnce() {
        val p = UUID.randomUUID()
        known()
        service.packArrived(p, sha)
        service.join(p)
        service.quit(p)
        service.join(p)
        assertThat(sink.sent).containsExactly(p)
    }

    @Test
    fun aQuitDropsAnUnusedCarry() {
        val p = UUID.randomUUID()
        known()
        service.packArrived(p, sha)
        service.quit(p)
        service.join(p)
        assertThat(sink.sent).containsExactly(p)
    }

    @Test
    fun aRefusedLoginDropsItsCarry() {
        val p = UUID.randomUUID()
        known()
        service.packArrived(p, sha)
        service.loginRefused(p) // e.g. the session load failed after the old server answered
        service.join(p) // a later login straight onto this server, within the TTL
        assertThat(sink.sent).containsExactly(p)
    }

    @Test
    fun carriedBeforeFirstFetchIsNotPushed() {
        val p = UUID.randomUUID()
        val q = UUID.randomUUID()
        sink.online.add(p)
        sink.online.add(q)
        service.packArrived(p, sha)
        service.join(p)
        service.join(q)
        assertThat(sink.sent).isEmpty()
        known()
        assertThat(sink.sent).containsExactly(q)
    }

    @Test
    fun carriedPlayerRefreshFailureOnlyLogs() {
        val p = UUID.randomUUID()
        known()
        service.packArrived(p, sha)
        service.join(p)
        service.status(p, ResourcePackService.PACK_ID, Status.FAILED_DOWNLOAD)
        assertThat(sink.kicks).isEmpty()
    }

    @Test
    fun loadedRecordsTheShaThatWasSent() {
        val p = UUID.randomUUID()
        known()
        val first = sha
        service.join(p)
        sha = "9".repeat(40) // fetched later, but p's client loaded what it was sent
        service.status(p, ResourcePackService.PACK_ID, Status.SUCCESSFULLY_LOADED)
        assertThat(service.loadedPack(p)).isEqualTo(first)
    }

    // ── /pack ──

    @Test
    fun resendSendsTheCurrentPack() {
        val p = UUID.randomUUID()
        known()
        service.join(p)
        service.status(p, ResourcePackService.PACK_ID, Status.SUCCESSFULLY_LOADED)
        assertThat(service.resend(p)).isTrue()
        assertThat(sink.sent).containsExactly(p, p)
    }

    @Test
    fun resendDeclineDoesNotKick() {
        val p = UUID.randomUUID()
        known()
        service.join(p)
        service.status(p, ResourcePackService.PACK_ID, Status.SUCCESSFULLY_LOADED)
        service.resend(p)
        service.status(p, ResourcePackService.PACK_ID, Status.ACCEPTED)
        service.status(p, ResourcePackService.PACK_ID, Status.DECLINED)
        assertThat(sink.kicks).isEmpty()
        // A later join request is not a /pack request: declining it kicks.
        service.quit(p)
        service.join(p)
        service.status(p, ResourcePackService.PACK_ID, Status.DECLINED)
        assertThat(sink.kicks).containsExactly("declined")
    }

    @Test
    fun aDeclineAfterTheResendWasAnsweredKicks() {
        val p = UUID.randomUUID()
        known()
        service.join(p)
        service.status(p, ResourcePackService.PACK_ID, Status.SUCCESSFULLY_LOADED)
        service.resend(p)
        service.status(p, ResourcePackService.PACK_ID, Status.SUCCESSFULLY_LOADED)
        service.status(p, ResourcePackService.PACK_ID, Status.DECLINED) // a later pushed pack
        assertThat(sink.kicks).containsExactly("declined")
    }

    @Test
    fun resendWithoutPackOrForBedrockSendsNothing() {
        val p = UUID.randomUUID()
        val bed = UUID.randomUUID()
        bedrock.add(bed)
        assertThat(service.resend(p)).isFalse()
        known()
        assertThat(service.resend(bed)).isFalse()
        assertThat(sink.sent).isEmpty()
    }

    @Test
    fun aFailedFetchWithNothingPendingStillRetries() {
        down = true
        service.start()
        sched.advance(0)
        service.changed()
        sched.advance(10_000)
        assertThat(fetches).isEqualTo(2)
        sched.advance(60_000)
        assertThat(fetches).isEqualTo(3)
    }
}
