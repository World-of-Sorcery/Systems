package me.hektortm.wossystems.systems.mail

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Unit tests for [MailSettings]: defaults, clamping, what is ignored. */
class MailSettingsTest {

    @Test
    fun defaultsForEmptyAndBrokenJson() {
        for (json in arrayOf(null, "", "not json", "[]", "{}")) {
            val s = MailSettings.parse(json)
            assertThat(s.box.rows).isEqualTo(6)
            assertThat(s.box.mailSlots).hasSize(45).startsWith(0).endsWith(44)
            assertThat(s.box.buttons.getValue("prev").slot).isEqualTo(45)
            assertThat(s.box.buttons.getValue("next").slot).isEqualTo(53)
            assertThat(s.box.buttons.getValue("close").slot).isEqualTo(49)
            assertThat(s.general.timezone).isEqualTo("Europe/Berlin")
            assertThat(s.general.dateFormat).isEqualTo("dd.MM.yyyy HH:mm")
            assertThat(s.letter.showSender).isTrue()
            assertThat(s.letter.labels["claim"]).isEqualTo("Claim")
        }
    }

    @Test
    fun rowsClampedAndSlotsDropped() {
        val s = MailSettings.parse("""{"box":{"rows":9,"mail_slots":[1,2,99,-1],"buttons":{"next":{"slot":70}}}}""")
        assertThat(s.box.rows).isEqualTo(6)
        assertThat(s.box.mailSlots).containsExactly(1, 2)
        assertThat(s.box.buttons).doesNotContainKey("next")

        val small = MailSettings.parse("""{"box":{"rows":1}}""")
        assertThat(small.box.rows).isEqualTo(3)
        assertThat(small.box.mailSlots).hasSize(18) // rows 1–2; the last row holds the buttons
        assertThat(small.box.buttons.getValue("prev").slot).isEqualTo(18)
    }

    @Test
    fun buttonsKeepTheirItemAndLabel() {
        val s = MailSettings.parse("""{"box":{"buttons":{"claim_all":{"slot":47,"item":{"kind":"material","id":"hopper"},"label":"Take all"}}}}""")
        val b = s.box.buttons.getValue("claim_all")
        assertThat(b.slot).isEqualTo(47)
        assertThat(b.item!!.id).isEqualTo("hopper")
        assertThat(b.label).isEqualTo("Take all")
    }

    @Test
    fun unknownKeysIgnoredAndColoursDefault() {
        val s = MailSettings.parse("""{"box":{"title":"Post","colours":{"unclaimed":"&b"},"surprise":1}}""")
        assertThat(s.box.title).isEqualTo("Post")
        assertThat(s.box.colours["unclaimed"]).isEqualTo("&b")
        assertThat(s.box.colours["claimed"]).isEqualTo("&7")
    }
}
