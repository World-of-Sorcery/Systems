package me.hektortm.wossystems.systems.magic.cast

import org.bukkit.util.Vector
import java.util.function.IntPredicate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sin

/** The pure maths of the cone, chain, orbit and the area forms (more-nodes spec §4.3). */
object Geometry {

    /** Whether `p` is within `range` of `apex` and within half of `angleDeg` of `axis`. */
    @JvmStatic
    fun inCone(apex: Vector, axis: Vector, range: Double, angleDeg: Double, p: Vector): Boolean {
        val to = p.clone().subtract(apex)
        val d = to.length()
        if (d > range) return false
        if (d < 1.0E-9) return true
        return Math.toDegrees(axis.angle(to).toDouble()) <= angleDeg / 2
    }

    /** A round column of radius `r` standing `h` high on `c`. */
    @JvmStatic
    fun inCylinder(c: Vector, r: Double, h: Double, p: Vector): Boolean {
        val dy = p.y - c.y
        if (dy < 0 || dy > h) return false
        val dx = p.x - c.x
        val dz = p.z - c.z
        return dx * dx + dz * dz <= r * r
    }

    /**
     * A wall standing on `c` across `facing` (made flat): `width` wide,
     * `height` high and 1 block thick.
     */
    @JvmStatic
    fun inWall(c: Vector, facing: Vector, width: Double, height: Double, p: Vector): Boolean {
        val along = ParticleShapes.horizontal(facing)
        val across = Vector(-along.z, 0.0, along.x)
        val d = p.clone().subtract(c)
        if (d.y < 0 || d.y > height) return false
        return abs(d.dot(along)) <= 0.5 && abs(d.dot(across)) <= width / 2
    }

    /** Orb `i` of `n`, evenly around `c` at `r`, `h` up, the whole ring turned `angleDeg`. */
    @JvmStatic
    fun orbitPoint(c: Vector, r: Double, h: Double, angleDeg: Double, i: Int, n: Int): Vector {
        val a = Math.toRadians(angleDeg + 360.0 * i / maxOf(1, n))
        return c.clone().add(Vector(cos(a) * r, h, sin(a) * r))
    }

    /**
     * The blocks of a fake block form, as offsets from the point's block: single; a sphere
     * of `r`; a flat ring at `r`; a column `r` up; a wall `2r + 1`
     * wide across `facing` (made flat) and `r + 1` high.
     */
    @JvmStatic
    fun fakeCells(form: String, r: Int, facing: Vector): List<IntArray> {
        val cells = LinkedHashMap<String, IntArray>()
        val add = { c: IntArray -> cells.putIfAbsent(c[0].toString() + "," + c[1] + "," + c[2], c) }
        when (form) {
            "sphere" -> {
                for (x in -r..r) for (y in -r..r) for (z in -r..r) if (x * x + y * y + z * z <= r * r) add(intArrayOf(x, y, z))
            }
            "ring" -> {
                if (r == 0) add(intArrayOf(0, 0, 0))
                for (x in -r..r) for (z in -r..r) {
                    val d = hypot(x.toDouble(), z.toDouble())
                    if (r > 0 && d >= r - 0.5 && d < r + 0.5) add(intArrayOf(x, 0, z))
                }
            }
            "column" -> for (y in 0..r) add(intArrayOf(0, y, 0))
            "wall" -> {
                val along = ParticleShapes.horizontal(facing)
                val ax = -along.z
                val az = along.x
                for (s in -r..r) for (y in 0..r) add(intArrayOf((ax * s).roundToLong().toInt(), y, (az * s).roundToLong().toInt()))
            }
            else -> add(intArrayOf(0, 0, 0))
        }
        return ArrayList(cells.values)
    }

    /**
     * The nearest candidate within `range` of `from` that is not `used` and
     * that `allowed` accepts (line of sight, PvP …), or -1.
     */
    @JvmStatic
    fun chainNext(from: Vector, candidates: List<Vector>, range: Double, used: Set<Int>, allowed: IntPredicate): Int {
        var best = -1
        var bestD = range * range
        for (i in candidates.indices) {
            if (used.contains(i)) continue
            val d = candidates[i].distanceSquared(from)
            if (d <= bestD && allowed.test(i)) {
                best = i
                bestD = d
            }
        }
        return best
    }
}
