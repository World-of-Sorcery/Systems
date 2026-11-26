package me.hektortm.wossystems.text

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class TimeFormatTest {

    @Test
    fun formatsMinutesSecondsAndHundredths() {
        assertThat(TimeFormat.millis(0)).isEqualTo("0:00.00")
        assertThat(TimeFormat.millis(5070)).isEqualTo("0:05.07")
        assertThat(TimeFormat.millis(83459)).isEqualTo("1:23.45")
    }

    @Test
    fun addsHoursFromOneHour() {
        assertThat(TimeFormat.millis(3723400)).isEqualTo("1:02:03.40")
    }

    @Test
    fun formatCooldownTimeChoosesTheRightGranularity() {
        assertThat(TimeFormat.cooldown(0)).isEqualTo("00")
        assertThat(TimeFormat.cooldown(59)).isEqualTo("59")
        assertThat(TimeFormat.cooldown(60)).isEqualTo("01:00")
        assertThat(TimeFormat.cooldown(3599)).isEqualTo("59:59")
        assertThat(TimeFormat.cooldown(3600)).isEqualTo("01:00:00")
        assertThat(TimeFormat.cooldown(86400)).isEqualTo("1d 00:00:00")
        assertThat(TimeFormat.cooldown(90061)).isEqualTo("1d 01:01:01")
    }
}
