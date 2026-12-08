package me.hektortm.wossystems.systems.interactions

import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/** A hologram line that reads the same for everyone is filled in once per pass; the others per player. */
class HologramLinesTest {
    private val alex = player("Alex")
    private val sam = player("Sam")
    private val key = InteractionKey("block:world:0.0:64.0:0.0")

    private val lookups = ArrayList<String>()
    private val lines = HologramLines { line, player, _ ->
        lookups.add(line + " for " + (player?.name ?: "everyone"))
        line?.replace("{player_name}", player?.name ?: "{player_name}")?.replace("{glyph:coin}", "©")
    }

    private fun player(name: String): Player {
        val p = mock(Player::class.java)
        `when`(p.name).thenReturn(name)
        return p
    }

    @Test
    fun aSharedLineIsFilledInOnceForEveryViewer() {
        assertThat(lines.text("{glyph:coin} Market", alex, key)).isEqualTo("© Market")
        assertThat(lines.text("{glyph:coin} Market", sam, key)).isEqualTo("© Market")
        assertThat(lookups).containsExactly("{glyph:coin} Market for everyone")
    }

    @Test
    fun aLineWithAPlayerPlaceholderIsFilledInForEachViewer() {
        assertThat(lines.text("Hello {player_name}", alex, key)).isEqualTo("Hello Alex")
        assertThat(lines.text("Hello {player_name}", sam, key)).isEqualTo("Hello Sam")
        assertThat(lookups).containsExactly("Hello {player_name} for Alex", "Hello {player_name} for Sam")
    }

    @Test
    fun theNextPassFillsSharedLinesInAgain() {
        lines.text("{glyph:coin} Market", alex, key)
        lines.beginPass()
        lines.text("{glyph:coin} Market", alex, key)
        assertThat(lookups).hasSize(2)
    }
}
