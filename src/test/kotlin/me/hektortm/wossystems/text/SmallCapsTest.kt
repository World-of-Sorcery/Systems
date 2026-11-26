package me.hektortm.wossystems.text

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class SmallCapsTest {

    @Test
    fun parseUniStaticMapsKnownCharsAndPassesThroughUnknown() {
        assertThat(SmallCaps.convert("abc")).isEqualTo("ᴀʙᴄ")
        assertThat(SmallCaps.convert("A")).isEqualTo("ᴀ")
        // A digit is remapped to a stylised glyph...
        assertThat(SmallCaps.convert("5")).isNotEqualTo("5")
        // ...but a character absent from the table is left untouched.
        assertThat(SmallCaps.convert("é")).isEqualTo("é")
    }

    /**
     * Pins the table entries around the `$` literal: a `$` read as a string template would
     * shift or drop them.
     */
    @Test
    fun parseUniStaticKeepsSymbolsAroundTheDollarSign() {
        assertThat(SmallCaps.convert("!@#\$%^&*")).isEqualTo("!@#\$%^&*")
        assertThat(SmallCaps.convert("\$a\$")).isEqualTo("\$ᴀ\$")
        assertThat(SmallCaps.convert("0 9~")).isEqualTo("𝟘 𝟡~")
    }
}
