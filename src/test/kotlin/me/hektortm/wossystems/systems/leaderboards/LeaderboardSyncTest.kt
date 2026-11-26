package me.hektortm.wossystems.systems.leaderboards

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** A board changed on one server is cleared and read again on the others of its realm. */
class LeaderboardSyncTest {
    private val cleared = ArrayList<String>()
    private val refreshed = ArrayList<String>()
    private val sync = NetworkLeaderboards("live", "live", { it.run() }, { cleared.add(it) }, { refreshed.add(it) })

    private fun from(server: String, realm: String, action: String): Envelope =
        Envelope(server, NetworkLeaderboards.CHANNEL, NetworkLeaderboards.body(realm, "b", action), null)

    @Test
    fun resetClearsStatInOnlineSessions() {
        sync.handle(from("live-2", "live", "reset"))
        sync.handle(from("live-2", "live", "end"))
        assertThat(cleared).containsExactly("b", "b")
        assertThat(refreshed).containsExactly("b", "b")
    }

    @Test
    fun lockOnlyRefreshes() {
        sync.handle(from("hub", "live", "lock"))
        assertThat(cleared).isEmpty()
        assertThat(refreshed).containsExactly("b")
    }

    @Test
    fun ignoresOwnServer() {
        sync.handle(from("live", "live", "reset"))
        assertThat(cleared).isEmpty()
        assertThat(refreshed).isEmpty()
    }

    @Test
    fun ignoresOtherRealm() {
        sync.handle(from("staging", "test", "reset"))
        assertThat(cleared).isEmpty()
        assertThat(refreshed).isEmpty()
    }

    @Test
    fun ignoresABadMessage() {
        sync.handle(Envelope("hub", NetworkLeaderboards.CHANNEL, JsonObject(), null))
        assertThat(refreshed).isEmpty()
    }
}
