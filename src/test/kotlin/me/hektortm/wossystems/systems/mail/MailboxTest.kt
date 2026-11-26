package me.hektortm.wossystems.systems.mail

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

/** Unit tests for the mailbox's server-free parts: one claim at a time, which mail sits where. */
class MailboxTest {

    @Test
    fun claimRefusedWhileOneIsRunning() {
        val gate = ClaimGate()
        val a = UUID.randomUUID()
        val b = UUID.randomUUID()
        assertThat(gate.tryBegin(a)).isTrue()
        assertThat(gate.tryBegin(a)).isFalse() // a second click before the API answered
        assertThat(gate.tryBegin(b)).isTrue() // another player is not held up
        gate.end(a)
        assertThat(gate.tryBegin(a)).isTrue()
    }

    @Test
    fun layoutPlacesNewestFirst() {
        val box = MailSettings.parse("{}").box
        val first = MailboxGui.slotsFor(box, 0, 46)
        assertThat(first).hasSize(45)
        assertThat(first[0]).isZero() // the newest mail in the first slot
        assertThat(first[44]).isEqualTo(44)
        val second = MailboxGui.slotsFor(box, 1, 46)
        assertThat(second).containsExactly(java.util.Map.entry(0, 45))
        assertThat(MailboxGui.pages(box, 46)).isEqualTo(2)
        assertThat(MailboxGui.pages(box, 0)).isEqualTo(1)
    }

    @Test
    fun layoutFollowsTheConfiguredSlots() {
        val box = MailSettings.parse("""{"box":{"rows":3,"mail_slots":[10,11,12]}}""").box
        assertThat(MailboxGui.slotsFor(box, 0, 5)).containsOnly(java.util.Map.entry(10, 0), java.util.Map.entry(11, 1), java.util.Map.entry(12, 2))
        assertThat(MailboxGui.slotsFor(box, 1, 5)).containsOnly(java.util.Map.entry(10, 3), java.util.Map.entry(11, 4))
        assertThat(MailboxGui.pages(box, 5)).isEqualTo(2)
    }
}
