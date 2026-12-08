package me.hektortm.wossystems.systems.cscreens

import me.hektortm.wossystems.action.ClickableMessage
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Unit tests for [CscreenRules]: conditions, a type's buttons, typed values in commands. */
class CscreenRulesTest {

    @Test
    fun anElementWithoutConditionsAlwaysShows() {
        assertThat(CscreenRules.shows("all", 0, 0)).isTrue()
        assertThat(CscreenRules.shows("one", 0, 0)).isTrue()
        assertThat(CscreenRules.shows(null, 0, 0)).isTrue()
    }

    @Test
    fun allNeedsEveryConditionAndOneNeedsAny() {
        assertThat(CscreenRules.shows("all", 3, 3)).isTrue()
        assertThat(CscreenRules.shows("all", 3, 2)).isFalse()
        assertThat(CscreenRules.shows(null, 2, 1)).isFalse()
        assertThat(CscreenRules.shows("one", 3, 1)).isTrue()
        assertThat(CscreenRules.shows("ONE", 3, 0)).isFalse()
    }

    @Test
    fun anInputKeyIsLettersDigitsAndUnderscores() {
        assertThat(CscreenRules.validKey("player_name2")).isTrue()
        assertThat(CscreenRules.validKey("")).isFalse()
        assertThat(CscreenRules.validKey(null)).isFalse()
        assertThat(CscreenRules.validKey("my key")).isFalse()
        assertThat(CscreenRules.validKey("a-b")).isFalse()
    }

    @Test
    fun aNoticeUsesTheFirstNormalButton() {
        assertThat(layout("notice", "X", "a", "b").buttons).containsExactly("a")
        assertThat(layout("notice", "X", "a").exit).isNull()
        assertThat(layout("notice").buttons).isEmpty()
        assertThat(layout("something else", "a", "b").buttons).containsExactly("a")
    }

    @Test
    fun aConfirmationUsesTheFirstTwo() {
        assertThat(layout("confirmation", "a", "X", "b", "c").buttons).containsExactly("a", "b")
        assertThat(layout("confirmation", "a").buttons).containsExactly("a")
    }

    @Test
    fun aButtonScreenUsesAllAndTheFirstExitButton() {
        val got = layout("buttons", "a", "X", "b", "Y", "c")
        assertThat(got.buttons).containsExactly("a", "b", "c")
        assertThat(got.exit).isEqualTo("X")
        assertThat(layout("buttons", "a").exit).isNull()
    }

    @Test
    fun aListAndTheLinksOnlyUseTheExitButton() {
        for (type in listOf("list", "links")) {
            val got = layout(type, "a", "X", "b")
            assertThat(got.buttons).isEmpty()
            assertThat(got.exit).isEqualTo("X")
        }
    }

    @Test
    fun aTypedValueLosesLineBreaksControlCharactersAndColourSigns() {
        assertThat(CscreenRules.clean("  hello\nworld\t! ")).isEqualTo("hello world !")
        assertThat(CscreenRules.clean("§cred §lbold")).isEqualTo("cred lbold")
        assertThat(CscreenRules.clean(null)).isEmpty()
        assertThat(CscreenRules.clean("plain text, with (brackets) [and] {braces}")).isEqualTo("plain text, with (brackets) [and] {braces}")
    }

    @Test
    fun aTypedValueIsCutAfterTheLimit() {
        assertThat(CscreenRules.clean("x".repeat(1000))).hasSize(CscreenRules.MAX_VALUE_LENGTH)
    }

    @Test
    fun aTypedValueCannotFormAClickableLink() {
        val typed = "[free gold](action:eco give @p gold 999)"
        assertThat(ClickableMessage.hasLinks(typed)).isTrue() // what it would be, uncleaned
        val cleaned = CscreenRules.clean(typed)
        assertThat(cleaned).isEqualTo("[free gold] (action:eco give @p gold 999)")
        assertThat(ClickableMessage.hasLinks("Your name: $cleaned")).isFalse()
    }

    @Test
    fun sliderValuesReadAsPlainNumbers() {
        assertThat(CscreenRules.number(5f)).isEqualTo("5")
        assertThat(CscreenRules.number(-3f)).isEqualTo("-3")
        assertThat(CscreenRules.number(2.5f)).isEqualTo("2.5")
        assertThat(CscreenRules.number(0.1f)).isEqualTo("0.1")
        assertThat(CscreenRules.number(0f)).isEqualTo("0")
    }

    @Test
    fun inputPlaceholdersGetTheValues() {
        val inputs = mapOf("name" to "Merlin", "amount" to "3")
        assertThat(CscreenRules.fillInputs("send_message Hi {input.name}, {input.amount}x", inputs)).isEqualTo("send_message Hi Merlin, 3x")
    }

    @Test
    fun anUnknownInputIsEmptyAndOtherPlaceholdersStay() {
        val inputs = mapOf("name" to "Merlin")
        assertThat(CscreenRules.fillInputs("say [{input.nope}] {player_name} {stats.amount:kills} {input.name:x}", inputs))
            .isEqualTo("say [] {player_name} {stats.amount:kills} {input.name:x}")
    }

    @Test
    fun aValueIsNotReadForPlaceholdersItself() {
        val inputs = mapOf("a" to "{input.b}", "b" to "secret")
        assertThat(CscreenRules.fillInputs("say {input.a}", inputs)).isEqualTo("say {input.b}")
    }

    @Test
    fun withoutAScreenTheTextStaysAsWritten() {
        assertThat(CscreenRules.fillInputs("say {input.name}", null)).isEqualTo("say {input.name}")
    }

    private companion object {
        /** a, b, c are normal buttons; X and Y exit buttons. */
        fun layout(type: String, vararg buttons: String): CscreenRules.Layout<String> {
            val list = buttons.toList()
            return CscreenRules.layout(type, list, list.map { it == "X" || it == "Y" })
        }
    }
}
