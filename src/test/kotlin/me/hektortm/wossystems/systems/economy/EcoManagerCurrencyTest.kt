package me.hektortm.wossystems.systems.economy

import me.hektortm.wossystems.systems.economy.model.Currency
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Which currency a player means by what they typed. */
class EcoManagerCurrencyTest {

    @Test
    fun byId_inAnyCase() {
        assertThat(EcoManager.findCurrency(CURRENCIES, "gold")!!.id).isEqualTo("gold")
        assertThat(EcoManager.findCurrency(CURRENCIES, "GOLD")!!.id).isEqualTo("gold")
        assertThat(EcoManager.findCurrency(CURRENCIES, " House_Points ")!!.id).isEqualTo("house_points")
    }

    @Test
    fun byName_withUnderscoresForSpaces() {
        assertThat(EcoManager.findCurrency(CURRENCIES, "Gold_Coins")!!.id).isEqualTo("gold")
        assertThat(EcoManager.findCurrency(CURRENCIES, "house points")!!.id).isEqualTo("house_points")
    }

    @Test
    fun unknownIsNull() {
        assertThat(EcoManager.findCurrency(CURRENCIES, "silver")).isNull()
        assertThat(EcoManager.findCurrency(CURRENCIES, "")).isNull()
        assertThat(EcoManager.findCurrency(CURRENCIES, null)).isNull()
    }

    private companion object {
        val CURRENCIES: Map<String, Currency> = linkedMapOf(
            "gold" to Currency("gold", "Gold Coins", "⛃", "&6", false),
            "house_points" to Currency("house_points", "House Points", null, null, true),
        )
    }
}
