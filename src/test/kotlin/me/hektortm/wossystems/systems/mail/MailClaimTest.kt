package me.hektortm.wossystems.systems.mail

import com.google.gson.JsonParser
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.systems.mail.MailRules.ClaimAnswer
import me.hektortm.wossystems.systems.mail.model.Mail
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.logging.Logger

/** A claim's answer, whatever comes back: the gate is freed and nothing is lost. */
class MailClaimTest {

    @Test
    fun anUnexpectedFailureIsAnAnswerToo() {
        val r = client { _, _, _, _ -> throw IllegalStateException("boom") }.claim(PLAYER, 7).join()
        assertThat(r.mail).isNull()
        assertThat(r.error).isEqualTo("failed")
    }

    @Test
    fun theApiCodeIsKept() {
        val r = client { _, _, _, _ -> throw ApiException(409, "mail_claimed", "claimed") }.claim(PLAYER, 7).join()
        assertThat(r.error).isEqualTo("mail_claimed")
    }

    @Test
    fun whatTheAnswerLeadsTo() {
        assertThat(MailRules.claimAnswer(true, MailClient.ClaimResult(MAIL, null))).isEqualTo(ClaimAnswer.GIVE)
        // Claimed in the API, but the player left meanwhile: the items go back to their mailbox.
        assertThat(MailRules.claimAnswer(false, MailClient.ClaimResult(MAIL, null))).isEqualTo(ClaimAnswer.MAIL_BACK)
        assertThat(MailRules.claimAnswer(true, MailClient.ClaimResult(null, "mail_claimed"))).isEqualTo(ClaimAnswer.ALREADY)
        assertThat(MailRules.claimAnswer(true, MailClient.ClaimResult(null, "failed"))).isEqualTo(ClaimAnswer.FAILED)
    }

    private companion object {
        val PLAYER: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555")

        val MAIL: Mail = Mail.fromJson(
            JsonParser.parseString(
                """{"id":7,"sender_kind":"server","sender_name":"Server","subject":"Hi","claimable":true,"attachments":[],"claim_commands":[]}""",
            ).asJsonObject,
        )

        fun client(api: MailClient.Api): MailClient = MailClient(api, { it.run() }, Logger.getAnonymousLogger())
    }
}
