package me.hektortm.wossystems.systems.mail

import me.hektortm.wossystems.systems.mail.cmd.MailCommand
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Unit tests for how `/mail send …` is read: a package to a player, or a preset to targets. */
class MailCommandTest {

    @Test
    fun presetFormNeedsTwoWords() {
        assertThat(MailCommand.parseSend(arrayOf("Steve"))).isEqualTo(MailCommand.SendPlayer("Steve"))
        assertThat(MailCommand.parseSend(arrayOf("online", "welcome"))).isEqualTo(MailCommand.SendPreset("online", "welcome"))
        assertThat(MailCommand.parseSend(arrayOf("Steve", "welcome"))).isEqualTo(MailCommand.SendPreset("Steve", "welcome"))
        assertThat(MailCommand.parseSend(arrayOf())).isNull()
        assertThat(MailCommand.parseSend(arrayOf("a", "b", "c"))).isNull()
    }

    @Test
    fun targetsOfAPreset() {
        assertThat(MailCommand.SendPreset.everyone("all")).isTrue()
        assertThat(MailCommand.SendPreset.everyone("ONLINE")).isTrue()
        assertThat(MailCommand.SendPreset.everyone("Steve")).isFalse()
    }
}
