package me.hektortm.wossystems.systems.magic.cast

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.bukkit.util.Vector
import org.junit.jupiter.api.Test
import java.util.Random

class SteeringTest {

    private fun degrees(a: Vector, b: Vector): Double = Math.toDegrees(a.angle(b).toDouble())

    @Test
    fun turnsAtOnceWhenZero() {
        val turned = Steering.turnToward(Vector(1, 0, 0), Vector(0, 1, 0), 0.0)
        assertThat(turned.x).isCloseTo(0.0, within(1e-6))
        assertThat(turned.y).isCloseTo(1.0, within(1e-6))
        assertThat(turned.z).isCloseTo(0.0, within(1e-6))
        assertThat(turned.length()).isCloseTo(1.0, within(1e-6))
    }

    @Test
    fun turnLimitedPerTick() {
        val vel = Vector(2, 0, 0)
        val turned = Steering.turnToward(vel, Vector(0, 2, 0), 10.0)
        assertThat(turned.length()).isCloseTo(2.0, within(1e-6))
        assertThat(degrees(vel, turned)).isCloseTo(10.0, within(1e-6))
    }

    @Test
    fun reflectOffFloor() {
        val reflected = Steering.reflect(Vector(1, -1, 0), Vector(0, 1, 0))
        assertThat(reflected.x).isCloseTo(1.0, within(1e-6))
        assertThat(reflected.y).isCloseTo(1.0, within(1e-6))
        assertThat(reflected.z).isCloseTo(0.0, within(1e-6))
    }

    @Test
    fun fanIsSymmetric() {
        val dir = Vector(0, 0, 1)
        val fan = Steering.spread(dir, 3, 10.0, "fan", Random(42))
        assertThat(fan).hasSize(3)
        assertThat(degrees(dir, fan[1])).isCloseTo(0.0, within(1e-6))
        assertThat(degrees(dir, fan[0])).isCloseTo(10.0, within(1e-6))
        assertThat(degrees(dir, fan[2])).isCloseTo(10.0, within(1e-6))
        assertThat(fan[0].x).isCloseTo(-fan[2].x, within(1e-6))
    }

    @Test
    fun randomStaysInCone() {
        val dir = Vector(1, 0, 0)
        val spread = Steering.spread(dir, 20, 15.0, "random", Random(123))
        assertThat(spread).hasSize(20)
        for (v in spread) assertThat(degrees(dir, v)).isLessThanOrEqualTo(15.0 + 1e-6)
    }

    @Test
    fun spreadCountMatches() {
        val dir = Vector(0.3, -0.2, 1.0)
        for (count in 1..8) {
            assertThat(Steering.spread(dir, count, 10.0, "fan", Random(1))).hasSize(count)
            assertThat(Steering.spread(dir, count, 10.0, "random", Random(1))).hasSize(count)
        }
    }

    @Test
    fun reflectOffWall() {
        val reflected = Steering.reflect(Vector(1.0, 0.0, 0.5), Vector(-1, 0, 0))
        assertThat(reflected.x).isCloseTo(-1.0, within(1e-6))
        assertThat(reflected.y).isCloseTo(0.0, within(1e-6))
        assertThat(reflected.z).isCloseTo(0.5, within(1e-6))
    }

    @Test
    fun returnHeadsToCaster() {
        val toCaster = Vector(0, 1, -10)
        val back = Steering.turnToward(Vector(0.0, 0.0, 1.5), toCaster, 0.0)
        assertThat(back.length()).isCloseTo(1.5, within(1e-6))
        assertThat(degrees(back, toCaster)).isCloseTo(0.0, within(1e-4))
    }

    @Test
    fun speedEndsAt005() {
        assertThat(Steering.nextSpeed(1.0, 0.1)).isEqualTo(1.1)
        assertThat(Steering.nextSpeed(3.9, 0.2)).isEqualTo(4.0)
        assertThat(Steering.nextSpeed(0.06, -0.02)).isEqualTo(0.0)
        assertThat(Steering.nextSpeed(0.05, 0.0)).isEqualTo(0.0)
    }
}
