package me.hektortm.wossystems.systems.economy

import me.hektortm.wossystems.systems.economy.model.Currency
import me.hektortm.wossystems.util.Operations
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Balances stay within a currency's limits whatever the operation. */
class EcoManagerLimitsTest {

    @Test
    fun aGiveIsCutToTheMaximum() {
        assertThat(EcoManager.newBalance(CAPPED, 80, 50, Operations.GIVE)).isEqualTo(100)
        assertThat(EcoManager.newBalance(CAPPED, 100, 1, Operations.GIVE)).isEqualTo(100)
        assertThat(EcoManager.newBalance(FREE, 80, 50, Operations.GIVE)).isEqualTo(130)
    }

    @Test
    fun aSetIsKeptWithinZeroAndTheMaximum() {
        assertThat(EcoManager.newBalance(CAPPED, 0, 5000, Operations.SET)).isEqualTo(100)
        assertThat(EcoManager.newBalance(CAPPED, 50, -5, Operations.SET)).isEqualTo(0)
    }

    @Test
    fun aTakeStopsAtZero_andResetIsZero() {
        assertThat(EcoManager.newBalance(FREE, 30, 50, Operations.TAKE)).isEqualTo(0)
        assertThat(EcoManager.newBalance(FREE, 30, 0, Operations.RESET)).isEqualTo(0)
    }

    @Test
    fun anUnknownCurrencyHasNoMaximum() {
        assertThat(EcoManager.newBalance(null, 10, 1_000_000, Operations.GIVE)).isEqualTo(1_000_010)
        assertThat(EcoManager.newBalance(null, 10, 50, Operations.TAKE)).isEqualTo(0)
    }

    @Test
    fun theRulesComeWithTheCurrency() {
        assertThat(CAPPED.isPayable).isFalse()
        assertThat(CAPPED.maxBalance).isEqualTo(100)
        assertThat(FREE.isPayable).isTrue() // the default
        assertThat(FREE.maxBalance).isZero()
    }

    private companion object {
        val CAPPED = Currency("gems", "Gems", null, "&b", false, false, 100)
        val FREE = Currency("gold", "Gold", null, "&6", false)
    }
}
