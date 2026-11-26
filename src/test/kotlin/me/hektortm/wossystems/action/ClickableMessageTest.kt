package me.hektortm.wossystems.action

import me.hektortm.wossystems.action.ClickableMessage.Kind
import me.hektortm.wossystems.action.ClickableMessage.Link
import me.hektortm.wossystems.action.ClickableMessage.Part
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Unit tests for [ClickableMessage]: the clickable parts of a send_message. */
class ClickableMessageTest {

    @Test
    fun aMessageWithoutALinkIsOnePieceOfText() {
        assertThat(ClickableMessage.parse("&aHello [VIP] (really)")).containsExactly(Part("&aHello [VIP] (really)", null))
        assertThat(ClickableMessage.hasLinks("&aHello [VIP] (really)")).isFalse()
        assertThat(ClickableMessage.parse("")).containsExactly(Part("", null))
    }

    @Test
    fun aLinkSplitsTheMessage() {
        assertThat(ClickableMessage.parse("&aDone, [&eclick here](interaction:daily_rewards)&a to get your rewards")).containsExactly(
            Part("&aDone, ", null),
            Part("&eclick here", Link(Kind.INTERACTION, "daily_rewards", false)),
            Part("&a to get your rewards", null),
        )
        assertThat(ClickableMessage.hasLinks("[x](url:https://example.com)")).isTrue()
    }

    @Test
    fun anActionKeepsItsWholeCommand() {
        assertThat(ClickableMessage.parse("[Shop](action:gui open @p shop:2)")).containsExactly(
            Part("Shop", Link(Kind.ACTION, "gui open @p shop:2", false)),
        )
    }

    @Test
    fun repeatLetsItBeClickedAgain() {
        assertThat(ClickableMessage.parse("[Menu](repeat:interaction:menu)")).containsExactly(
            Part("Menu", Link(Kind.INTERACTION, "menu", true)),
        )
    }

    @Test
    fun severalLinksEachKeepTheirTarget() {
        assertThat(ClickableMessage.parse("[A](interaction:a) or [B](url:https://b.example)")).containsExactly(
            Part("A", Link(Kind.INTERACTION, "a", false)),
            Part(" or ", null),
            Part("B", Link(Kind.URL, "https://b.example", false)),
        )
    }

    @Test
    fun bracketsWithoutAKnownTargetStayText() {
        assertThat(ClickableMessage.hasLinks("[x](something:else)")).isFalse()
        assertThat(ClickableMessage.hasLinks("[x](interaction:)")).isFalse()
        assertThat(ClickableMessage.hasLinks("[x] (interaction:a)")).isFalse()
    }
}
