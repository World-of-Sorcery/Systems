package me.hektortm.wossystems.systems.moderation.cmd

import me.hektortm.wossystems.systems.moderation.EntryKind
import me.hektortm.wossystems.systems.moderation.PunishTime
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration

class PunishArgsTest {
    private fun parse(kind: EntryKind, line: String) = PunishArgs.parse(kind, line.split(" ").filter { it.isNotEmpty() }.toTypedArray())

    @Test
    fun aBanNeedsATime() {
        assertThat(parse(EntryKind.BAN, "Steve 7d griefing the hub"))
            .isEqualTo(PunishArgs.Ok("Steve", PunishTime.For(Duration.ofDays(7)), "griefing the hub"))
        assertThat(parse(EntryKind.MUTE, "Steve perm spam")).isEqualTo(PunishArgs.Ok("Steve", PunishTime.Permanent, "spam"))
        assertThat(parse(EntryKind.BAN, "Steve griefing")).isEqualTo(PunishArgs.BadTime("griefing"))
        assertThat(parse(EntryKind.BAN, "Steve griefing the hub")).isEqualTo(PunishArgs.BadTime("griefing"))
    }

    @Test
    fun aReasonIsNeeded() {
        assertThat(parse(EntryKind.BAN, "Steve 7d")).isEqualTo(PunishArgs.Usage)
        assertThat(parse(EntryKind.BAN, "Steve")).isEqualTo(PunishArgs.Usage)
        assertThat(parse(EntryKind.KICK, "Steve")).isEqualTo(PunishArgs.Usage)
        assertThat(parse(EntryKind.NOTE, "")).isEqualTo(PunishArgs.Usage)
    }

    @Test
    fun theOtherKindsHaveNoTime() {
        assertThat(parse(EntryKind.WARNING, "Steve 7d late")).isEqualTo(PunishArgs.Ok("Steve", null, "7d late"))
    }
}
