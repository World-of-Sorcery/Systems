package me.hektortm.wossystems.systems.mail

import com.google.gson.JsonParser
import me.hektortm.wossystems.systems.mail.MailRules.StackNeed
import me.hektortm.wossystems.systems.mail.model.Mail
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Unit tests for [MailRules]: room for a claim, the sender line, status, player mail refusals. */
class MailRulesTest {

    @Test
    fun fitsNeedsRoomForEveryStack() {
        val needs = listOf(StackNeed(64, 64, 0), StackNeed(10, 64, 10), StackNeed(20, 16, 0))
        assertThat(MailRules.slotsNeeded(needs)).isEqualTo(3) // 1 + 0 (merges) + 2 (20 of a 16-stack)
        assertThat(MailRules.fits(needs, 3)).isTrue()
        assertThat(MailRules.fits(needs, 2)).isFalse()
        assertThat(MailRules.slotsNeeded(listOf(StackNeed(64, 64, 30)))).isEqualTo(1)
        assertThat(MailRules.slotsNeeded(listOf())).isZero()
    }

    @Test
    fun senderLineForEachKind() {
        assertThat(MailRules.senderLine(mail("""{$BASE"sender_kind":"server","sender_name":"Server","claimable":false}"""), "Server")).isEqualTo("Server")
        assertThat(MailRules.senderLine(mail("""{$BASE"sender_kind":"server","sender_name":"The Ministry","claimable":false}"""), "Server"))
            .isEqualTo("The Ministry · Server")
        assertThat(MailRules.senderLine(mail("""{$BASE"sender_kind":"overflow","sender_name":"Server","claimable":true}"""), "Server")).isEqualTo("Server")
        assertThat(MailRules.senderLine(mail("""{$BASE"sender_kind":"player","sender_name":"Steve","claimable":true}"""), "Server")).isEqualTo("Steve")
    }

    @Test
    fun statusOrder() {
        val claimable = """"sender_kind":"server","sender_name":"Server","claimable":true"""
        val message = """"sender_kind":"server","sender_name":"Server","claimable":false"""
        assertThat(MailRules.status(mail("""{$BASE$claimable,"read_at":"2026-11-06T12:01:00Z"}"""))).isEqualTo("unclaimed")
        assertThat(MailRules.status(mail("""{$BASE$claimable,"claimed_at":"2026-11-06T12:01:00Z"}"""))).isEqualTo("claimed")
        assertThat(MailRules.status(mail("""{$BASE$message,"read_at":null}"""))).isEqualTo("new")
        assertThat(MailRules.status(mail("""{$BASE$message,"read_at":"2026-11-06T12:01:00Z"}"""))).isEqualTo("read")
    }

    @Test
    fun playerMailRefusals() {
        val now = 100_000L
        assertThat(MailRules.refusePlayerMail(true, true, listOf(false), 0, now)).contains("send.self")
        assertThat(MailRules.refusePlayerMail(false, false, listOf(false), 0, now)).contains("send.unknown")
        assertThat(MailRules.refusePlayerMail(false, true, listOf(false, true), 0, now)).contains("send.unstashable")
        assertThat(MailRules.refusePlayerMail(false, true, listOf(false), now - 10_000, now)).contains("send.cooldown")
        assertThat(MailRules.refusePlayerMail(false, true, listOf(), 0, now)).contains("send.empty")
        assertThat(MailRules.refusePlayerMail(false, true, listOf(false, false), now - 31_000, now)).isEmpty()
    }

    @Test
    fun noClaimOnHub() {
        assertThat(MailRules.claimAllowedHere("hub")).isFalse()
        assertThat(MailRules.claimAllowedHere("HUB")).isFalse()
        assertThat(MailRules.claimAllowedHere("live")).isTrue()
        assertThat(MailRules.claimAllowedHere("")).isTrue() // the untagged single server
    }

    @Test
    fun overflowSubjectIsCut() {
        assertThat(MailRules.overflowSubject("x".repeat(80))).hasSize(64)
        assertThat(MailRules.overflowSubject("  ")).isEqualTo("Inventory full")
    }

    @Test
    fun mailJsonRoundTrip() {
        val m = mail(
            "{" + BASE + """"sender_kind":"player","sender_name":"Steve","sender_uuid":"22222222-3333-4444-5555-666666666666","claimable":true,""" +
                """"icon":{"kind":"citem","id":"letter"},""" +
                """"attachments":[{"kind":"citem","id":"ruby","amount":3},{"kind":"material","id":"diamond","amount":2},""" +
                """{"kind":"stack","data":"AAAA","summary":{"material":"diamond_sword","amount":1,"name":"Excalibur","citem":""}}],""" +
                """"claim_commands":["say hi"],"preset_id":"welcome"}""",
        )
        assertThat(m.id).isEqualTo(7)
        assertThat(m.senderUuid).hasToString("22222222-3333-4444-5555-666666666666")
        assertThat(m.icon!!.kind).isEqualTo("citem")
        assertThat(m.attachments).hasSize(3)
        assertThat(m.attachments[0].amount).isEqualTo(3)
        assertThat(m.attachments[2].summary!!.name).isEqualTo("Excalibur")
        assertThat(m.claimCommands).containsExactly("say hi")
        assertThat(m.presetId).isEqualTo("welcome")
        assertThat(m.claimable).isTrue()
        assertThat(m.createdAt.toEpochMilli()).isEqualTo(1_793_962_800_500L) // 2026-11-06T11:00:00.5Z
        val back = m.attachments[2].toJson()
        assertThat(back.get("data").asString).isEqualTo("AAAA")
        assertThat(back.getAsJsonObject("summary").get("material").asString).isEqualTo("diamond_sword")
    }

    private companion object {
        const val BASE = """"id":7,"subject":"Hi","body":"","icon":null,"icon_opened":null,""" +
            """"attachments":[],"claim_commands":[],"preset_id":null,"created_at":"2026-11-06T12:00:00.5+01:00","""

        fun mail(json: String): Mail = Mail.fromJson(JsonParser.parseString(json).asJsonObject)
    }
}
