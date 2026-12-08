package me.hektortm.wossystems.systems.magic.cast

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class SpellVisualsTest {

    @Test
    fun hexColours() {
        assertThat(SpellVisuals.rgb("#FF8000")).isEqualTo(0xFF8000)
        assertThat(SpellVisuals.rgb("wand")).isEqualTo(-1)
        assertThat(SpellVisuals.rgb("")).isEqualTo(-1)
    }
}
