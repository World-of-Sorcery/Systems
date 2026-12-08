package me.hektortm.wossystems.placeholder

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Which texts read the same for every player, so a hologram line can be filled in once for all. */
class PerPlayerTest {

    @Test
    fun plainTextAndSharedTokensAreTheSameForEveryone() {
        assertThat(Placeholders.perPlayer(null)).isFalse()
        assertThat(Placeholders.perPlayer("&6Welcome to the market")).isFalse()
        assertThat(Placeholders.perPlayer("{glyph:coin} {shift:-4}{text:runes:open}")).isFalse()
        assertThat(Placeholders.perPlayer("Kills so far: {global_stats.amount:kills}")).isFalse()
        assertThat(Placeholders.perPlayer("tellraw {\"text\":\"hi\"}")).isFalse() // braces that are no token
    }

    @Test
    fun anythingThatCanDependOnThePlayerIsPerPlayer() {
        assertThat(Placeholders.perPlayer("Hello {player_name}")).isTrue()
        assertThat(Placeholders.perPlayer("{cooldowns.duration:daily}")).isTrue() // also per binding
        assertThat(Placeholders.perPlayer("{economy.balance:gold}")).isTrue()
        assertThat(Placeholders.perPlayer("{leaderboard.rank:fishing}")).isTrue() // the viewer's own rank
        assertThat(Placeholders.perPlayer("{citems.lore:wand}")).isTrue() // may hold player tokens itself
        assertThat(Placeholders.perPlayer("{server_motto}")).isTrue() // a constant may too
        assertThat(Placeholders.perPlayer("{glyph:coin} {stats.amount:kills}")).isTrue()
    }
}
