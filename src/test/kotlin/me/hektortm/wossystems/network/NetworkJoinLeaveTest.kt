package me.hektortm.wossystems.network

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import me.hektortm.wosCore.presence.NetworkOnline
import me.hektortm.wosCore.presence.NetworkPlayer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/** "joined" / "left" only when a player enters or leaves the network. */
class NetworkJoinLeaveTest {

    private val published = ArrayList<JsonObject>()
    private val shown = ArrayList<String>()
    private var now: Instant = T0

    private fun server(id: String): NetworkJoinLeave =
        NetworkJoinLeave(id, { it.run() }, { channel, body ->
            assertThat(channel).isEqualTo(NetworkJoinLeave.CHANNEL)
            published.add(body)
        }, { shown.add(it) }, { now })

    /** A list asked for just before the join at T0 (at pre-login). */
    private fun asked(players: List<NetworkPlayer>): NetworkOnline.Snapshot = NetworkOnline.Snapshot(players, T0.minusMillis(300))

    private fun envelope(from: String, body: JsonObject): Envelope = Envelope(from, NetworkJoinLeave.CHANNEL, body, null)

    @Test
    fun aListAskedAfterTheJoinOrNoneIsNoJoin() {
        val live = server("live")

        // Asked after the join: this server may already have reported Alex, hiding the hub.
        live.joined(ALEX, "Alex", false, NetworkOnline.Snapshot(listOf(NetworkPlayer(ALEX, "Alex", "live")), T0.plusSeconds(1)), T0)
        live.joined(ALEX, "Alex", false, null, T0) // wos-api did not answer

        assertThat(shown).isEmpty()
        assertThat(published).isEmpty()
    }

    @Test
    fun switchIsNotJoin() {
        val live = server("live")

        live.joined(ALEX, "Alex", false, asked(listOf(NetworkPlayer(ALEX, "Alex", "hub"))), T0)

        assertThat(shown).isEmpty()
        assertThat(published).isEmpty()
    }

    @Test
    fun arrivalIsPublishedAtOnceWithoutALine() {
        val live = server("live")

        live.arrived(ALEX, "Alex")

        assertThat(shown).isEmpty()
        assertThat(published).hasSize(1)
        assertThat(published[0].get("event").asString).isEqualTo("join")
        assertThat(published[0].get("announce").asBoolean).isFalse()
        server("hub").handle(envelope("live", published[0]))
        assertThat(shown).isEmpty()
    }

    @Test
    fun networkJoinIsShownOnEveryServer() {
        val live = server("live")
        live.joined(ALEX, "Alex", true, asked(listOf()), T0)
        assertThat(shown).containsExactly(NetworkJoinLeave.joinLine("Alex", true))
        assertThat(published).hasSize(1)
        assertThat(published[0].get("announce").asBoolean).isTrue()

        shown.clear()
        server("hub").handle(envelope("live", published[0]))
        assertThat(shown).containsExactly(NetworkJoinLeave.joinLine("Alex", true))
    }

    @Test
    fun switchIsNotLeave() {
        val hub = server("hub")
        // live says Alex arrived there just after the hub saw the quit.
        now = T0.plusSeconds(1)
        hub.handle(envelope("live", NetworkJoinLeave.body(ALEX, "Alex", "join", false, false)))

        hub.quitSettled(ALEX, "Alex", T0, false)

        assertThat(shown).isEmpty()
        assertThat(published).isEmpty()
    }

    @Test
    fun switchBeforeTheQuitIsNotLeave() {
        val hub = server("hub")
        // Velocity: the arrival on live comes in before the hub sees the quit.
        now = T0.minusSeconds(1)
        hub.handle(envelope("live", NetworkJoinLeave.body(ALEX, "Alex", "join", false, false)))

        hub.quitSettled(ALEX, "Alex", T0, false)

        assertThat(shown).isEmpty()
    }

    @Test
    fun arrivalAtLoginBeforeASlowConfigurationIsNotLeave() {
        val hub = server("hub")
        // live accepted the login (arrival at PlayerLoginEvent); the hub lets go while the
        // configuration phase on live is still running, 4 s later.
        now = T0.minusSeconds(4)
        hub.handle(envelope("live", NetworkJoinLeave.body(ALEX, "Alex", "join", false, false)))

        hub.quitSettled(ALEX, "Alex", T0, false)

        assertThat(shown).isEmpty()
        assertThat(published).isEmpty()
    }

    @Test
    fun theArrivalAgainAtTheJoinCoversAQuitAfterALongConfiguration() {
        val hub = server("hub")
        // Login arrival 20 s before the hub sees the quit (the hub only lets go after live's
        // configuration phase): too old on its own ...
        now = T0.minusSeconds(20)
        hub.handle(envelope("live", NetworkJoinLeave.body(ALEX, "Alex", "join", false, false)))
        // ... but live sends it again at the join, right around the quit.
        now = T0.plusMillis(200)
        hub.handle(envelope("live", NetworkJoinLeave.body(ALEX, "Alex", "join", false, false)))

        hub.quitSettled(ALEX, "Alex", T0, false)

        assertThat(shown).isEmpty()
    }

    @Test
    fun aLoginArrivalAloneLongBeforeTheQuitIsLeave() {
        // Why the join sends it again: an arrival older than JOIN_GRACE before the quit does not count.
        val hub = server("hub")
        now = T0.minusSeconds(20)
        hub.handle(envelope("live", NetworkJoinLeave.body(ALEX, "Alex", "join", false, false)))

        hub.quitSettled(ALEX, "Alex", T0, false)

        assertThat(shown).containsExactly(NetworkJoinLeave.leaveLine("Alex"))
    }

    @Test
    fun networkLeaveIsShownOnEveryServer() {
        val hub = server("hub")
        hub.quitSettled(ALEX, "Alex", T0, false)
        assertThat(shown).containsExactly(NetworkJoinLeave.leaveLine("Alex"))
        assertThat(published).hasSize(1)
        assertThat(published[0].get("event").asString).isEqualTo("quit")

        shown.clear()
        server("live").handle(envelope("hub", published[0]))
        assertThat(shown).containsExactly(NetworkJoinLeave.leaveLine("Alex"))
    }

    @Test
    fun backOnThisServerIsNotLeave() {
        server("hub").quitSettled(ALEX, "Alex", T0, true)
        assertThat(shown).isEmpty()
        assertThat(published).isEmpty()
    }

    @Test
    fun ownMessagesAreSkipped() {
        val hub = server("hub")
        hub.handle(envelope("hub", NetworkJoinLeave.body(ALEX, "Alex", "join", true, false)))
        hub.handle(envelope("live", JsonObject())) // bad body
        assertThat(shown).isEmpty()
        // Its own join did not count as a join elsewhere.
        hub.quitSettled(ALEX, "Alex", T0, false)
        assertThat(shown).containsExactly(NetworkJoinLeave.leaveLine("Alex"))
    }

    private companion object {
        val ALEX: UUID = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")
        val T0: Instant = Instant.parse("2026-10-17T12:00:00Z")
    }
}
