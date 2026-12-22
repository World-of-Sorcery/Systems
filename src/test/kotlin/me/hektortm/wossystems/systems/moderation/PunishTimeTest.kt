package me.hektortm.wossystems.systems.moderation

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

/** The times of /mute and /ban, and how the rest of one is shown. */
class PunishTimeTest {

    @Test
    fun readsDurations() {
        val expected = mapOf(
            "30m" to Duration.ofMinutes(30), "12h" to Duration.ofHours(12), "7d" to Duration.ofDays(7),
            "2w" to Duration.ofDays(14), "1d12h" to Duration.ofHours(36), "1D" to Duration.ofDays(1),
            "1m" to Duration.ofMinutes(1), "3650d" to Duration.ofDays(3650),
        )
        for ((text, duration) in expected) assertThat(PunishTime.parse(text)).`as`(text).isEqualTo(PunishTime.For(duration))
    }

    @Test
    fun readsPermanent() {
        for (text in listOf("perm", "permanent", "PERM")) assertThat(PunishTime.parse(text)).`as`(text).isEqualTo(PunishTime.Permanent)
    }

    @Test
    fun refusesEverythingElse() {
        for (text in listOf("", "7", "7x", "0m", "-1d", "d7", "12h1d", "1d1d", "30s", "3651d", "99999999999999999999d", "9999999999999w", "1d ")) {
            assertThat(PunishTime.parse(text)).`as`(text).isNull()
        }
    }

    @Test
    fun showsTheTwoLargestUnits() {
        val now = Instant.parse("2026-12-22T12:00:00Z")
        val expected = mapOf(
            Duration.ofHours(6 * 24 + 4).plusMinutes(30) to "6 days 4 hours",
            Duration.ofDays(1) to "1 day",
            Duration.ofMinutes(61) to "1 hour 1 minute",
            Duration.ofDays(1).plusMinutes(5) to "1 day 5 minutes",
            Duration.ofSeconds(59) to "less than a minute",
            Duration.ofSeconds(-5) to "less than a minute",
        )
        for ((rest, text) in expected) assertThat(PunishTime.left(now.plus(rest), now)).isEqualTo(text)
    }
}
