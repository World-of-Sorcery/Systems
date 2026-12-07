package me.hektortm.wossystems.systems.magic.cast

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.bukkit.util.Vector
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

class GeometryTest {

    private val o = Vector(0, 64, 0)

    private fun at(x: Double, y: Double, z: Double): Vector = o.clone().add(Vector(x, y, z))

    @Test
    fun coneEdge() {
        val axis = Vector(0, 0, 1)
        // 60° full opening: 30° each side; range 6
        val inside = o.clone().add(Vector(sin(Math.toRadians(29.0)), 0.0, cos(Math.toRadians(29.0))).multiply(5))
        val outsideAngle = o.clone().add(Vector(sin(Math.toRadians(31.0)), 0.0, cos(Math.toRadians(31.0))).multiply(5))
        val outsideRange = at(0.0, 0.0, 6.1)
        assertThat(Geometry.inCone(o, axis, 6.0, 60.0, inside)).isTrue()
        assertThat(Geometry.inCone(o, axis, 6.0, 60.0, outsideAngle)).isFalse()
        assertThat(Geometry.inCone(o, axis, 6.0, 60.0, outsideRange)).isFalse()
        assertThat(Geometry.inCone(o, axis, 6.0, 60.0, at(0.0, 0.0, -1.0))).isFalse()
        assertThat(Geometry.inCone(o, axis, 6.0, 180.0, at(5.0, 0.0, 0.01))).isTrue()
    }

    @Test
    fun cylinderHeight() {
        assertThat(Geometry.inCylinder(o, 3.0, 2.0, at(2.9, 1.9, 0.0))).isTrue()
        assertThat(Geometry.inCylinder(o, 3.0, 2.0, at(0.0, 2.1, 0.0))).isFalse()
        assertThat(Geometry.inCylinder(o, 3.0, 2.0, at(0.0, -0.1, 0.0))).isFalse()
        assertThat(Geometry.inCylinder(o, 3.0, 2.0, at(2.2, 0.0, 2.2))).isFalse()
    }

    @Test
    fun wallThickness() {
        val facing = Vector(0.0, -0.5, 1.0) // flattened to +z
        assertThat(Geometry.inWall(o, facing, 6.0, 3.0, at(2.9, 2.9, 0.4))).isTrue()
        assertThat(Geometry.inWall(o, facing, 6.0, 3.0, at(0.0, 1.0, 0.6))).isFalse()
        assertThat(Geometry.inWall(o, facing, 6.0, 3.0, at(3.1, 1.0, 0.0))).isFalse()
        assertThat(Geometry.inWall(o, facing, 6.0, 3.0, at(0.0, 3.1, 0.0))).isFalse()
    }

    @Test
    fun orbitEvenlySpaced() {
        val a = Geometry.orbitPoint(o, 2.0, 1.0, 0.0, 0, 4)
        val b = Geometry.orbitPoint(o, 2.0, 1.0, 0.0, 1, 4)
        val c = Geometry.orbitPoint(o, 2.0, 1.0, 0.0, 2, 4)
        for (v in listOf(a, b, c)) {
            assertThat(v.y).isCloseTo(65.0, within(1e-9))
            assertThat(hypot(v.x, v.z)).isCloseTo(2.0, within(1e-9))
        }
        assertThat(a.distance(b)).isCloseTo(sqrt(8.0), within(1e-9))
        assertThat(a.distance(c)).isCloseTo(4.0, within(1e-9))
        val turned = Geometry.orbitPoint(o, 2.0, 1.0, 90.0, 0, 4)
        assertThat(turned.distance(b)).isCloseTo(0.0, within(1e-9))
    }

    @Test
    fun chainNearestUnused() {
        val c = listOf(Vector(1, 0, 0), Vector(3, 0, 0), Vector(10, 0, 0))
        val used = HashSet<Int>()
        assertThat(Geometry.chainNext(Vector(0, 0, 0), c, 5.0, used) { true }).isEqualTo(0)
        used.add(0)
        assertThat(Geometry.chainNext(Vector(0, 0, 0), c, 5.0, used) { true }).isEqualTo(1)
        used.add(1)
        assertThat(Geometry.chainNext(Vector(0, 0, 0), c, 5.0, used) { true }).isEqualTo(-1)
    }

    @Test
    fun fakeBlockForms() {
        val north = Vector(0, 0, 1)
        assertThat(Geometry.fakeCells("single", 3, north)).containsExactly(intArrayOf(0, 0, 0))
        assertThat(Geometry.fakeCells("sphere", 1, north)).hasSize(7)
        assertThat(Geometry.fakeCells("column", 2, north)).containsExactly(intArrayOf(0, 0, 0), intArrayOf(0, 1, 0), intArrayOf(0, 2, 0))
        val ring = Geometry.fakeCells("ring", 2, north)
        assertThat(ring).isNotEmpty().allSatisfy { c ->
            assertThat(c[1]).isZero()
            assertThat(hypot(c[0].toDouble(), c[2].toDouble())).isBetween(1.5, 2.5)
        }
        val wall = Geometry.fakeCells("wall", 1, north) // 3 wide across the facing, 2 high
        assertThat(wall).hasSize(6).allSatisfy { c -> assertThat(c[2]).isZero() }
        assertThat(Geometry.fakeCells("sphere", 0, north)).hasSize(1)
    }

    @Test
    fun chainSkipsRejected() {
        val c = listOf(Vector(1, 0, 0), Vector(2, 0, 0))
        assertThat(Geometry.chainNext(Vector(0, 0, 0), c, 5.0, setOf()) { i -> i != 0 }).isEqualTo(1)
        assertThat(Geometry.chainNext(Vector(0, 0, 0), c, 5.0, setOf()) { false }).isEqualTo(-1)
    }
}
