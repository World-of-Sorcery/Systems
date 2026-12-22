package me.hektortm.wossystems.web

import me.hektortm.wosCore.server.ServerIdentity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class WebhookRulesTest {

    /** The identity Core builds from the environment alone (no yaml section). */
    private fun fromEnv(env: Map<String, String>): ServerIdentity = ServerIdentity.from(null, env)

    private fun live(): Boolean = WebhookRules.refusesContent(fromEnv(mapOf("WOS_SERVER_TAG" to "live")))

    /** A write made with the web service token has no editor: the reload still happens, without a title. */
    @Test
    fun anEmptyOrOddEditorIsNoEditor() {
        assertThat(WebhookRules.editor("")).isNull()
        assertThat(WebhookRules.editor(null)).isNull()
        assertThat(WebhookRules.editor("not-a-uuid")).isNull()
        assertThat(WebhookRules.editor("0f8fad5b-d9cb-469f-a165-70867728950e")).hasToString("0f8fad5b-d9cb-469f-a165-70867728950e")
        assertThat(WebhookRules.editor("0f8fad5bd9cb469fa16570867728950e")).hasToString("0f8fad5b-d9cb-469f-a165-70867728950e")
    }

    @Test
    fun liveIgnoresCitems() {
        val live = live()
        assertThat(live).isTrue()
        assertThat(WebhookRules.accept("citems", live)).isFalse()
        assertThat(WebhookRules.accept("quests", live)).isFalse()
    }

    @Test
    fun livePassesPlayerMail() {
        // "this player has new mail": live players must see it at once.
        assertThat(WebhookRules.accept("player_mail", live())).isTrue()
        assertThat(WebhookRules.accept("mail", live())).isFalse()
    }

    @Test
    fun liveTakesPunishments() {
        assertThat(WebhookRules.accept("moderation", live())).isTrue()
    }

    @Test
    fun liveTakesChatFilterMessages() {
        assertThat(WebhookRules.accept("chat_filter", live())).isTrue()
    }

    @Test
    fun liveTakesBalance() {
        assertThat(WebhookRules.accept("player_balance", live())).isTrue()
    }

    @Test
    fun yamlLiveIsConfiguredToo() {
        assertThat(WebhookRules.refusesContent(ServerIdentity("live", "live"))).isTrue()
    }

    @Test
    fun stagingTakesCitems() {
        val live = WebhookRules.refusesContent(fromEnv(mapOf("WOS_SERVER_TAG" to "staging")))
        assertThat(live).isFalse()
        assertThat(WebhookRules.accept("citems", live)).isTrue()
        assertThat(WebhookRules.accept("lang", live)).isTrue()
        assertThat(WebhookRules.accept("player_balance", live)).isTrue()
    }

    @Test
    fun liveIgnoresLang() {
        assertThat(WebhookRules.accept("lang", live())).isFalse()
    }

    @Test
    fun unsetTagIsLegacyAndAcceptsCitems() {
        val unset = fromEnv(mapOf())
        assertThat(unset.configured()).isFalse()
        assertThat(WebhookRules.refusesContent(unset)).isFalse()
        assertThat(WebhookRules.accept("citems", WebhookRules.refusesContent(unset))).isTrue()
        // Core's own fallback before enable is the legacy server too.
        assertThat(WebhookRules.refusesContent(ServerIdentity.defaults())).isFalse()
    }

    @Test
    fun blankTagIsLegacy() {
        assertThat(WebhookRules.refusesContent(fromEnv(mapOf("WOS_SERVER_TAG" to " ")))).isFalse()
        assertThat(WebhookRules.refusesContent(fromEnv(mapOf("WOS_SERVER_TAG" to "")))).isFalse()
    }

    @Test
    fun playerResetIsAcceptedOnLive() {
        assertThat(WebhookRules.accept("player_reset", true)).isTrue()
        assertThat(WebhookRules.accept("player_reset", false)).isTrue()
    }

    /** A skin signed by the API is needed on every server, live too (looks show it). */
    @Test
    fun skinSignedAcceptedOnLive() {
        assertThat(WebhookRules.accept("skin_signed", live())).isTrue()
        assertThat(WebhookRules.accept("skins", live())).isFalse()
    }
}
