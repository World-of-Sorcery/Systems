package me.hektortm.wossystems.placeholder

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class MathsTest {

    @Test
    fun calculatesWithTheUsualOrder() {
        assertThat(Maths.calculate("5 + 3")).isEqualTo("8")
        assertThat(Maths.calculate("2 + 3 * 4")).isEqualTo("14")
        assertThat(Maths.calculate("(2 + 3) * 4")).isEqualTo("20")
        assertThat(Maths.calculate("10 - 2 - 3")).isEqualTo("5")
        assertThat(Maths.calculate("17 % 5")).isEqualTo("2")
        assertThat(Maths.calculate("-5 + 2")).isEqualTo("-3")
        assertThat(Maths.calculate("3 - -2")).isEqualTo("5")
    }

    @Test
    fun showsDecimalsOnlyWhenNeeded() {
        assertThat(Maths.calculate("10 / 4")).isEqualTo("2.5")
        assertThat(Maths.calculate("10 / 2")).isEqualTo("5")
        assertThat(Maths.calculate("10 / 3")).isEqualTo("3.33")
        assertThat(Maths.calculate("0.1 + 0.2")).isEqualTo("0.3")
        assertThat(Maths.calculate("2.5 * 2")).isEqualTo("5")
        assertThat(Maths.calculate("1 - 1.001")).isEqualTo("0")
    }

    @Test
    fun knowsItsFunctions() {
        assertThat(Maths.calculate("floor(10 / 4)")).isEqualTo("2")
        assertThat(Maths.calculate("ceil(10 / 4)")).isEqualTo("3")
        assertThat(Maths.calculate("round(2.5)")).isEqualTo("3")
        assertThat(Maths.calculate("abs(3 - 10)")).isEqualTo("7")
        assertThat(Maths.calculate("min(4, 9, 2)")).isEqualTo("2")
        assertThat(Maths.calculate("MAX(4, 9) * 2")).isEqualTo("18")
    }

    @Test
    fun leavesWhatIsNoCalculation() {
        assertThat(Maths.calculate("5")).isNull() // no operator
        assertThat(Maths.calculate("player_name")).isNull()
        assertThat(Maths.calculate("1 / 0")).isNull()
        assertThat(Maths.calculate("5 % 0")).isNull()
        assertThat(Maths.calculate("2 +")).isNull()
        assertThat(Maths.calculate("(2 + 3")).isNull()
        assertThat(Maths.calculate("2 + 3)")).isNull()
        assertThat(Maths.calculate("min(4)")).isNull()
        assertThat(Maths.calculate("pow(2, 3)")).isNull()
        assertThat(Maths.calculate("\"text\":\"a-b\"")).isNull()
        assertThat(Maths.calculate("1.2.3 + 1")).isNull()
        assertThat(Maths.calculate("")).isNull()
    }

    @Test
    fun powersTrigAndPi() {
        assertThat(Maths.calculate("2 ^ 3")).isEqualTo("8")
        assertThat(Maths.calculate("-2^2")).isEqualTo("-4")
        assertThat(Maths.calculate("2^3^2")).isEqualTo("512") // right to left
        assertThat(Maths.calculate("2 ^ -1")).isEqualTo("0.5")
        assertThat(Maths.calculate("sqrt(16) + cos(0)")).isEqualTo("5")
        assertThat(Maths.calculate("round(pi * 100)")).isEqualTo("314")
        assertThat(Maths.calculate("floor(rand())")).isEqualTo("0")
        assertThat(Maths.calculate("rand(1)")).isNull()
    }

    @Test
    fun compiledFormulasTakeVariables() {
        val f = Maths.compile("cos(a) * R + i", "i", "a", "r")
        assertThat(f.eval(2.0, 0.0, 3.0)).isEqualTo(5.0)
        assertThat(f.eval(0.0, Math.PI, 1.0)).isEqualTo(-1.0)
        val div = Maths.compile("1 / i", "i")
        assertThat(div.eval(4.0)).isEqualTo(0.25)
        assertThatThrownBy { div.eval(0.0) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { Maths.compile("q + 1", "i") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { Maths.compile("1 2") }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun fillsCalculationsInsideTexts() {
        assertThat(Maths.fill("You have {5 + 3} gold")).isEqualTo("You have 8 gold")
        assertThat(Maths.fill("{{5 + 3} * 2}")).isEqualTo("16")
        assertThat(Maths.fill("eco give @p gold {floor(25 / 2)}")).isEqualTo("eco give @p gold 12")
        assertThat(Maths.fill("{a} {5} {1/0}")).isEqualTo("{a} {5} {1/0}")
        assertThat(Maths.fill("tellraw @p {\"text\":\"a-b\"}")).isEqualTo("tellraw @p {\"text\":\"a-b\"}")
        assertThat(Maths.fill("{{input.amount} * 2}")).isEqualTo("{{input.amount} * 2}") // not filled in yet
        assertThat(Maths.fill("} {2+2")).isEqualTo("} {2+2")
        assertThat(Maths.fill(null)).isNull()
    }
}
