package me.hektortm.wossystems.systems.resourcepack

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.event.player.PlayerResourcePackStatusEvent.Status
import org.junit.jupiter.api.Test

class PackRulesTest {

    @Test
    fun declinedKicksAsDeclined() {
        assertThat(PackRules.onStatus(Status.DECLINED, true)).isEqualTo(PackRules.Outcome.KICK_DECLINED)
        assertThat(PackRules.onStatus(Status.DECLINED, false)).isEqualTo(PackRules.Outcome.KICK_DECLINED)
    }

    @Test
    fun failuresOfTheJoinRequestKickAsFailed() {
        for (s in FAILURES) {
            assertThat(PackRules.onStatus(s, true)).`as`(s.name).isEqualTo(PackRules.Outcome.KICK_FAILED)
        }
    }

    @Test
    fun failuresOfARefreshAreOnlyLogged() {
        for (s in FAILURES) {
            assertThat(PackRules.onStatus(s, false)).`as`(s.name).isEqualTo(PackRules.Outcome.LOG_FAILED)
        }
    }

    @Test
    fun otherStatusesDoNothing() {
        for (s in listOf(Status.ACCEPTED, Status.DOWNLOADED, Status.SUCCESSFULLY_LOADED)) {
            assertThat(PackRules.onStatus(s, true)).`as`(s.name).isEqualTo(PackRules.Outcome.NONE)
            assertThat(PackRules.onStatus(s, false)).`as`(s.name).isEqualTo(PackRules.Outcome.NONE)
        }
        assertThat(PackRules.onStatus(null, true)).isEqualTo(PackRules.Outcome.NONE)
    }

    @Test
    fun tooOldBelow772Only() {
        assertThat(PackRules.tooOld(771)).isTrue()
        assertThat(PackRules.tooOld(772)).isFalse()
        assertThat(PackRules.tooOld(-1)).isFalse()
        assertThat(PackRules.tooOld(0)).isFalse()
    }

    private companion object {
        val FAILURES = listOf(Status.FAILED_DOWNLOAD, Status.INVALID_URL, Status.FAILED_RELOAD, Status.DISCARDED)
    }
}
