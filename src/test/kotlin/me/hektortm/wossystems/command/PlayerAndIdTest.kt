package me.hektortm.wossystems.command

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PlayerAndIdTest {

    private fun of(vararg args: String) = PlayerAndId.of(arrayOf(*args)) { it == "global_fish" || it == "kills" }

    @Test
    fun aGlobalIdStandsAlone() {
        val t = of("global_fish", "5")!!
        assertThat(t.player).isNull()
        assertThat(t.id).isEqualTo("global_fish")
        assertThat(t.rest).containsExactly("5")
        assertThat(t.owner).isEqualTo("the server")
    }

    @Test
    fun aPlayersIdNeedsThePlayer() {
        assertThat(of("kills")).isNull()
        assertThat(of("global_unknown")).isNull()
        assertThat(of()).isNull()
    }
}
