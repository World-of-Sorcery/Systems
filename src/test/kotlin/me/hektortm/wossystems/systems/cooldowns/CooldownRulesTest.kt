package me.hektortm.wossystems.systems.cooldowns

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant

class CooldownRulesTest {
    private val now = Instant.parse("2026-01-01T12:00:00Z").toEpochMilli()

    @Test
    fun remainingSecondsCountsDownFromTheDuration() {
        val start = Instant.ofEpochMilli(now - 25_500)
        assertThat(CooldownRules.remainingSeconds(start, 60, now)).isEqualTo(35)
        assertThat(CooldownRules.remainingSeconds(start, 25, now)).isEqualTo(0)
        assertThat(CooldownRules.remainingSeconds(start, 10, now)).isEqualTo(-15)
    }

    @Test
    fun theIdOfALocalKeyIsThePartBeforeTheSeparator() {
        assertThat(CooldownRules.cooldownId("chest", false)).isEqualTo("chest")
        assertThat(CooldownRules.cooldownId("lever" + SEP + "world,1,2,3", true)).isEqualTo("lever")
    }

    @Test
    fun dueKeysAreTheOnesThatRanOut() {
        val running = linkedMapOf(
            "short" to Instant.ofEpochMilli(now - 11_000),
            "long" to Instant.ofEpochMilli(now - 11_000),
            "exact" to Instant.ofEpochMilli(now - 30_000),
            "unknown" to Instant.ofEpochMilli(now),
        )
        val durations = mapOf("short" to 10L, "long" to 60L, "exact" to 30L)

        val due = CooldownRules.dueKeys(running, false, now) { durations[it] ?: 0 }

        // "unknown" has no definition (duration 0): it counts as run out, as before.
        assertThat(due).containsExactly("short", "exact", "unknown")
    }

    @Test
    fun localKeysUseTheDurationOfTheirCooldown() {
        val running = mapOf(
            "lever" + SEP + "a" to Instant.ofEpochMilli(now - 5_000),
            "lever" + SEP + "b" to Instant.ofEpochMilli(now - 50_000),
        )
        val due = CooldownRules.dueKeys(running, true, now) { if (it == "lever") 20L else error("asked for $it") }
        assertThat(due).containsExactly("lever" + SEP + "b")
    }

    @Test
    fun nothingRunningGivesNothingDue() {
        assertThat(CooldownRules.dueKeys(emptyMap(), false, now) { error("no duration needed") }).isEmpty()
    }

    private companion object {
        val SEP = 0.toChar().toString()
    }
}
