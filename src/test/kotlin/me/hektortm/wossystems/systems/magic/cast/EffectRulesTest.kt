package me.hektortm.wossystems.systems.magic.cast

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.bukkit.potion.PotionEffectTypeCategory
import org.junit.jupiter.api.Test

class EffectRulesTest {

    @Test
    fun lifestealIsAShareOfWhatWasReallyLost() {
        assertThat(EffectRules.lifesteal(50.0, 20.0, 14.0)).isCloseTo(3.0, within(1e-9))
        assertThat(EffectRules.lifesteal(100.0, 5.0, 0.0)).isCloseTo(5.0, within(1e-9)) // overkill: only what it had
        assertThat(EffectRules.lifesteal(50.0, 10.0, 10.0)).isZero()                    // blocked
        assertThat(EffectRules.lifesteal(0.0, 20.0, 10.0)).isZero()
    }

    @Test
    fun takeAndDrainTakeAtMostWhatTheTargetHas() {
        assertThat(EffectRules.manaTaken(30.0, 10.0)).isEqualTo(10.0)
        assertThat(EffectRules.manaTaken(4.0, 10.0)).isEqualTo(4.0)
        assertThat(EffectRules.manaTaken(0.0, 10.0)).isZero()
    }

    @Test
    fun cleanseAndDispelPickByCategory() {
        assertThat(EffectRules.removes("harmful", PotionEffectTypeCategory.HARMFUL, false)).isTrue()
        assertThat(EffectRules.removes("harmful", PotionEffectTypeCategory.BENEFICIAL, false)).isFalse()
        assertThat(EffectRules.removes("harmful", PotionEffectTypeCategory.NEUTRAL, false)).isFalse()
        assertThat(EffectRules.removes("helpful", PotionEffectTypeCategory.BENEFICIAL, false)).isTrue()
        assertThat(EffectRules.removes("helpful", PotionEffectTypeCategory.HARMFUL, false)).isFalse()
        assertThat(EffectRules.removes("all", PotionEffectTypeCategory.NEUTRAL, false)).isTrue()
        assertThat(EffectRules.removes("one", PotionEffectTypeCategory.HARMFUL, false)).isFalse()
        assertThat(EffectRules.removes("one", PotionEffectTypeCategory.BENEFICIAL, true)).isTrue()
    }
}
