package me.hektortm.wossystems.systems.economy.model

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** A currency's colour, as staff type it, ready for messages. */
class CurrencyTest {

    @Test
    fun ampersandCodesBecomeSectionCodes() {
        assertThat(Currency.colorCode("&6")).isEqualTo("§6")
        assertThat(Currency.colorCode("&e&l")).isEqualTo("§e§l")
        assertThat(Currency.colorCode(" &A ")).isEqualTo("§A")
    }

    @Test
    fun hexColorsWork_withOrWithoutAmpersand() {
        assertThat(Currency.colorCode("#FFAA00")).isEqualTo("#FFAA00")
        assertThat(Currency.colorCode("&#FFAA00")).isEqualTo("#FFAA00")
    }

    @Test
    fun sectionCodesAndOtherTextAreKept() {
        assertThat(Currency.colorCode("§6")).isEqualTo("§6")
        assertThat(Currency.colorCode("&z")).isEqualTo("&z") // not a colour code
        assertThat(Currency.colorCode("&")).isEqualTo("&")
    }

    @Test
    fun noColorIsEmpty_neverNull() {
        assertThat(Currency.colorCode(null)).isEmpty()
        assertThat(Currency("gold", "Gold", null, null, false).color).isEmpty()
        assertThat(Currency("gold", "Gold", null, "&6", false).color).isEqualTo("§6")
    }
}
