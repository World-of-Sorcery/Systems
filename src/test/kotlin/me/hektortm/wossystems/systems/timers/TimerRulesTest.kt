package me.hektortm.wossystems.systems.timers

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant

class TimerRulesTest {

    @Test
    fun expiresOnlyPastTheMaxDuration() {
        assertThat(TimerRules.expired(START, 60, START.plusSeconds(60))).isFalse()
        assertThat(TimerRules.expired(START, 60, START.plusSeconds(61))).isTrue()
    }

    @Test
    fun elapsedIsInMilliseconds() {
        assertThat(TimerRules.elapsedMillis(START, START.plusMillis(83459))).isEqualTo(83459)
    }

    @Test
    fun onlyAFasterTimeIsANewBest() {
        assertThat(TimerRules.isNewBest(null, 5)).isTrue()
        assertThat(TimerRules.isNewBest(9000L, 9000)).isFalse()
        assertThat(TimerRules.isNewBest(9000L, 8999)).isTrue()
    }

    private companion object {
        val START: Instant = Instant.parse("2026-11-17T10:00:00Z")
    }
}
