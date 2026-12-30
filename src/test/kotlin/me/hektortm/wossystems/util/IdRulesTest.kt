package me.hektortm.wossystems.util

import me.hektortm.wossystems.util.IdRules.Period
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class IdRulesTest {

    @Test
    fun prefixesStackInAnyOrder() {
        assertThat(IdRules.of("global_weekly_fish")).isEqualTo(IdRules(global = true, period = Period.WEEKLY))
        assertThat(IdRules.of("weekly_global_fish")).isEqualTo(IdRules(global = true, period = Period.WEEKLY))
        assertThat(IdRules.of("daily_present_chest")).isEqualTo(IdRules(period = Period.DAILY, present = true))
        assertThat(IdRules.of("monthly_x").period).isEqualTo(Period.MONTHLY)
        assertThat(IdRules.of("yearly_x").period).isEqualTo(Period.YEARLY)
        assertThat(IdRules.of("temp_pass")).isEqualTo(IdRules(temp = true))
        assertThat(IdRules.of("tempremove_door")).isEqualTo(IdRules(tempRemove = true))
    }

    @Test
    fun onlyTheFrontCounts() {
        for (id in listOf("fish", "fish_daily_x", "globalfish", "daily", "temperature", "", null)) assertThat(IdRules.of(id)).isEqualTo(IdRules())
    }
}
