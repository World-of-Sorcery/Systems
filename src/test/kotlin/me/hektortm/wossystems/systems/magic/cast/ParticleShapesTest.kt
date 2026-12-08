package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.placeholder.Maths
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.bukkit.util.Vector
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt

class ParticleShapesTest {

    private fun plain(shape: String, points: Int, r: Double, h: Double, turns: Double) =
        ParticleShapes.Params.plain(shape, points, r, h, turns)

    /** A shape with every field but the formulas, spin, grow and trace at their plain values. */
    private fun params(
        shape: String, points: Int, r: Double, h: Double = 0.0, turns: Double = 0.0, strands: Int = 1,
        spin: Double = 0.0, grow: String = "none", trace: Boolean = false,
    ) = ParticleShapes.Params(shape, points, r, h, turns, strands, 5, null, null, null, spin, grow, trace)

    @Test
    fun ringPointsLieOnTheRadiusAndFlat() {
        val pts = ParticleShapes.draw(plain("ring", 16, 2.0, 0.0, 0.0), 0.0, 1.0)
        assertThat(pts).hasSize(16)
        for (q in pts) {
            assertThat(hypot(q[0], q[2])).isCloseTo(2.0, within(1e-9))
            assertThat(q[1]).isZero()
        }
        assertThat(pts[0][3]).isZero()
        assertThat(pts[15][3]).isEqualTo(1.0)
    }

    @Test
    fun cubePointsLieOnItsEdges() {
        val pts = ParticleShapes.draw(plain("cube", 48, 2.0, 0.0, 0.0), 0.0, 1.0)
        assertThat(pts).hasSize(48)
        for (q in pts) {
            var onFace = 0
            for (k in 0 until 3) {
                assertThat(abs(q[k])).isLessThanOrEqualTo(2 + 1e-9)
                if (abs(abs(q[k]) - 2) < 1e-9) onFace++
            }
            assertThat(onFace).`as`("an edge point is on two faces").isGreaterThanOrEqualTo(2)
        }
    }

    @Test
    fun coneHasABaseRingAndSlopesToTheTip() {
        val pts = ParticleShapes.draw(plain("cone", 40, 2.0, 3.0, 0.0), 0.0, 1.0)
        assertThat(pts).hasSize(40)
        var tip = false
        for (q in pts) {
            assertThat(q[1]).isBetween(-1e-9, 3 + 1e-9)
            val expected = 2 * (1 - q[1] / 3) // radius shrinks linearly to the tip
            assertThat(hypot(q[0], q[2])).isCloseTo(expected, within(1e-9))
            if (abs(q[1] - 3) < 1e-9) tip = true
        }
        assertThat(tip).isTrue()
        assertThat(pts.count { it[1] == 0.0 }).isEqualTo(20)
    }

    @Test
    fun heartStandsInItsPlaneWithinTheRadius() {
        val pts = ParticleShapes.draw(plain("heart", 60, 2.0, 0.0, 0.0), 0.0, 1.0)
        assertThat(pts).hasSize(60)
        for (q in pts) {
            assertThat(q[2]).isCloseTo(0.0, within(1e-12))
            assertThat(abs(q[0])).isLessThanOrEqualTo(2 + 1e-9)
            assertThat(q[1]).isBetween(-2.2, 1.6)
        }
        // the lowest point is the tip, in the middle
        val low = pts.minBy { it[1] }
        assertThat(low[0]).isCloseTo(0.0, within(0.2))
    }

    @Test
    fun sphereAndDome() {
        for (q in ParticleShapes.draw(plain("sphere", 50, 3.0, 0.0, 0.0), 0.0, 1.0)) {
            assertThat(sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2])).isCloseTo(3.0, within(1e-9))
        }
        assertThat(ParticleShapes.draw(plain("dome", 50, 3.0, 0.0, 0.0), 0.0, 1.0)).allSatisfy { q -> assertThat(q[1]).isPositive() }
    }

    @Test
    fun helixRisesAlongTheAxisAndStrandsSplitThePoints() {
        val pts = ParticleShapes.draw(params("helix", 20, 1.0, h = 4.0, turns = 2.0, strands = 2), 0.0, 1.0)
        assertThat(pts).hasSize(20)
        // The two strands start opposite each other at the bottom and both reach the top.
        assertThat(pts[0][0]).isCloseTo(1.0, within(1e-9))
        assertThat(pts[1][0]).isCloseTo(-1.0, within(1e-9))
        assertThat(pts[18][1]).isCloseTo(4.0, within(1e-9))
        assertThat(pts[19][1]).isCloseTo(4.0, within(1e-9))
    }

    @Test
    fun starAlternatesOuterAndInnerCorners() {
        val pts = ParticleShapes.draw(params("star", 10, 1.0), 0.0, 1.0)
        assertThat(hypot(pts[0][0], pts[0][2])).isCloseTo(1.0, within(1e-9))
        assertThat(hypot(pts[1][0], pts[1][2])).isCloseTo(0.4, within(1e-9))
    }

    @Test
    fun formulaUsesTheVariablesAndDropsPointsThatFail() {
        val x = Maths.compile("cos(a) * r + t", *ParticleShapes.VARIABLES)
        val y = Maths.compile("p * h", *ParticleShapes.VARIABLES)
        val z = Maths.compile("1 / i", *ParticleShapes.VARIABLES) // i = 0 fails
        val p = ParticleShapes.Params("formula", 4, 2.0, 6.0, 0.0, 1, 5, x, y, z, 0.0, "none", false)
        val pts = ParticleShapes.draw(p, 1.0, 1.0)
        assertThat(pts).hasSize(3)
        assertThat(pts[0][0]).isCloseTo(cos(Math.PI / 2) * 2 + 1, within(1e-9)) // i = 1
        assertThat(pts[2][1]).isCloseTo(6.0, within(1e-9))                       // i = 3, p = 1
    }

    @Test
    fun spinGrowAndTrace() {
        val first = ParticleShapes.draw(params("ring", 4, 1.0, spin = 90.0), 1.0, 1.0)[0] // a quarter turn after one second
        assertThat(first[0]).isCloseTo(0.0, within(1e-9))
        assertThat(first[2]).isCloseTo(1.0, within(1e-9))

        assertThat(ParticleShapes.draw(params("ring", 4, 2.0, grow = "out"), 0.0, 0.5)[0][0]).isCloseTo(1.0, within(1e-9))

        val trace = params("ring", 10, 1.0, trace = true)
        assertThat(ParticleShapes.draw(trace, 0.0, 0.3)).hasSize(3)
        assertThat(ParticleShapes.draw(trace, 0.0, 1.0)).hasSize(10)
    }

    @Test
    fun framesAreOrthonormalAndPointTheAxisRight() {
        for (dir in listOf(Vector(1.0, 0.3, 0.0), Vector(0, 1, 0), Vector(0, -1, 0), Vector(0.2, -0.5, -1.0))) {
            for (look in listOf(false, true)) {
                val f = ParticleShapes.frame(dir, look)
                for (v in f) assertThat(v.length()).isCloseTo(1.0, within(1e-9))
                assertThat(f[0].dot(f[1])).isCloseTo(0.0, within(1e-9))
                assertThat(f[1].dot(f[2])).isCloseTo(0.0, within(1e-9))
                assertThat(f[0].dot(f[2])).isCloseTo(0.0, within(1e-9))
                val axis = if (look) dir.clone().normalize() else Vector(0, 1, 0)
                assertThat(f[1].dot(axis)).isCloseTo(1.0, within(1e-9))
            }
        }
    }

    @Test
    fun trails() {
        val at = Vector(0, 0, 0)
        val dir = Vector(0, 0, 1)
        assertThat(ParticleShapes.trail("line", at, dir, 3.0, 0.5, 0.3, 0.5)).hasSize(1)
        val dbl = ParticleShapes.trail("double_helix", at, dir, 3.0, 0.5, 0.3, 0.5)
        assertThat(dbl).hasSize(2)
        assertThat(dbl[0].clone().add(dbl[1]).length()).isCloseTo(0.0, within(1e-9)) // opposite each other
        assertThat(dbl[0].length()).isCloseTo(0.3, within(1e-9))
        assertThat(ParticleShapes.trail("rings", at, dir, 3.1, 0.25, 0.3, 0.5)).hasSize(12) // passed block 3
        assertThat(ParticleShapes.trail("rings", at, dir, 3.6, 0.25, 0.3, 0.5)).isEmpty()
    }
}
