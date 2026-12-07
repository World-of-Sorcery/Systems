package me.hektortm.wossystems.systems.magic.cast

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.bukkit.util.Vector
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

/** Push / pull and turn (magic spec §3.3), without the server. */
class MovementTest {

    private val caster = Vector(0, 64, 0)
    private val target = Vector(4, 64, 0)
    private val point = Vector(0, 64, 4)
    private val casterLook = Vector(0, 0, -1)
    private val targetLook = Vector(-1, 0, 0)
    private val fixed = Vector(0.0, 0.0, 0.5)

    private fun push(direction: String) = Movement.push(direction, caster, target, point, casterLook, targetLook, fixed, 1.0, 0.0)

    private fun near(v: Vector, x: Double, y: Double, z: Double) {
        assertThat(v.x).isCloseTo(x, within(1e-6))
        assertThat(v.y).isCloseTo(y, within(1e-6))
        assertThat(v.z).isCloseTo(z, within(1e-6))
    }

    @Test
    fun everyDirection() {
        val d = 0.6 * 4 / sqrt(32.0)
        near(push("away_caster"), 0.6, 0.0, 0.0)
        near(push("toward_caster"), -0.6, 0.0, 0.0)
        near(push("away_point"), d, 0.0, -d)
        near(push("toward_point"), -d, 0.0, d)
        near(push("caster_look"), 0.0, 0.0, -0.6)
        near(push("target_look"), -0.6, 0.0, 0.0)
        near(push("up"), 0.0, 0.6, 0.0)
        near(push("vector"), 0.0, 0.0, 0.6) // normalised
    }

    @Test
    fun liftIsAddedUpward() {
        near(Movement.push("away_caster", caster, target, point, casterLook, targetLook, fixed, 2.0, 0.5), 1.2, 0.5, 0.0)
    }

    @Test
    fun noDirectionFallsBackToTheCastersLook() {
        // The caster pushing themself away from themself, or a zero vector.
        near(Movement.push("away_caster", caster, caster, point, casterLook, targetLook, fixed, 1.0, 0.0), 0.0, 0.0, -0.6)
        near(Movement.push("vector", caster, target, point, casterLook, targetLook, Vector(), 1.0, 0.0), 0.0, 0.0, -0.6)
        near(Movement.push("away_caster", caster, caster, point, Vector(), targetLook, fixed, 1.0, 0.0), 0.0, 0.0, 0.6)
    }

    @Test
    fun capsSpeed() {
        val v = Movement.cap(Vector(3, 4, 0), 4.0)
        assertThat(v.length()).isCloseTo(4.0, within(1e-6))
        near(Movement.cap(Vector(1, 1, 0), 4.0), 1.0, 1.0, 0.0)
    }

    @Test
    fun turnTargets() {
        val eye = Vector(0.0, 65.6, 0.0)
        val look = Vector(0, 0, 1)
        near(Movement.lookPoint("point", eye, look, point, caster, 0.0, 0.0), 0.0, 64.0, 4.0)
        near(Movement.lookPoint("caster", eye, look, point, Vector(1, 65, 1), 0.0, 0.0), 1.0, 65.0, 1.0)
        near(Movement.lookPoint("around", eye, look, point, caster, 0.0, 0.0), 0.0, 65.6, -1.0)
        near(Movement.lookPoint("set", eye, look, point, caster, 90.0, 0.0), -1.0, 65.6, 0.0) // yaw 90 = west
        near(Movement.lookPoint("set", eye, look, point, caster, 0.0, -90.0), 0.0, 66.6, 0.0) // pitch -90 = up
    }
}
