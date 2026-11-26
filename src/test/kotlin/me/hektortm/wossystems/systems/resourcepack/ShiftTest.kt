package me.hektortm.wossystems.systems.resourcepack

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ShiftTest {

    @Test
    fun negativeShiftsUseTheLargestStepsFirst() {
        assertThat(Shift.of(-169)).isEqualTo("\uF808\uF806\uF804\uF801")
        assertThat(Shift.of(-8)).isEqualTo("\uF804")
    }

    @Test
    fun positiveShiftsUseTheOtherRange() {
        assertThat(Shift.of(5)).isEqualTo("\uF823\uF821")
    }

    @Test
    fun zeroIsEmptyAndTheLimitIs1023() {
        assertThat(Shift.of(0)).isEmpty()
        assertThat(Shift.of(1023)).hasSize(10)
        assertThat(Shift.of(1024)).isNull()
        assertThat(Shift.of(-1024)).isNull()
    }
}
