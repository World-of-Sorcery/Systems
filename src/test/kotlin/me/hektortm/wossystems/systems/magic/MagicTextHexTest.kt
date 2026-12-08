package me.hektortm.wossystems.systems.magic

import me.hektortm.wossystems.text.ColorText
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * Magic messages (`MagicText.text`) turn hex colours with `ColorText.hex` before
 * their usual `&` codes, so a spell name with hex colours put into `%spell%`
 * shows coloured, not raw (spec 2026-11-11 §7). A plain "&" stays as it is.
 */
class MagicTextHexTest {

    @Test
    fun hexTurnsOnlyTheHexForms() {
        assertThat(ColorText.hex("#FF0000a&cb")).isEqualTo("§x§F§F§0§0§0§0a&cb")
        assertThat(ColorText.hex("<#00FF00>x")).isEqualTo("§x§0§0§F§F§0§0x")
        assertThat(ColorText.hex("&#0000FFy")).isEqualTo("§x§0§0§0§0§F§Fy")
        assertThat(ColorText.hex("Tom & Jerry #12")).isEqualTo("Tom & Jerry #12")
    }
}
