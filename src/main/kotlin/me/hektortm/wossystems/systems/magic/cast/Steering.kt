package me.hektortm.wossystems.systems.magic.cast

import org.bukkit.util.Vector
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** How bolts turn, bounce, speed up and spread (the maths, without the server). */
object Steering {

    /**
     * Rotates `vel` toward `desired` by at most `maxDegrees`, preserving the speed of `vel`.
     * If `maxDegrees <= 0`, turns all the way at once.
     */
    @JvmStatic
    fun turnToward(vel: Vector, desired: Vector, maxDegrees: Double): Vector {
        val speed = vel.length()
        if (speed < 1e-9 || desired.lengthSquared() < 1e-9) return vel.clone()
        val v = vel.clone().normalize()
        val d = desired.clone().normalize()
        val angleDeg = Math.toDegrees(v.angle(d).toDouble())
        if (maxDegrees <= 0 || angleDeg <= maxDegrees) return d.multiply(speed)
        var axis = v.clone().crossProduct(d)
        if (axis.lengthSquared() < 1e-9) {
            if (v.dot(d) < 0) {
                axis = if (abs(v.x) < 0.9) Vector(1, 0, 0).crossProduct(v) else Vector(0, 1, 0).crossProduct(v)
            } else {
                return vel.clone()
            }
        }
        axis.normalize()
        val th = Math.toRadians(maxDegrees)
        val kCrossV = axis.clone().crossProduct(v)
        val rot = v.clone().multiply(cos(th)).add(kCrossV.multiply(sin(th)))
        return rot.normalize().multiply(speed)
    }

    /** Reflects `vel` off a surface with given `normal`. */
    @JvmStatic
    fun reflect(vel: Vector, normal: Vector): Vector {
        if (normal.lengthSquared() < 1e-9) return vel.clone()
        val n = normal.clone().normalize()
        return vel.clone().subtract(n.multiply(2.0 * vel.dot(n)))
    }

    /**
     * Calculates the new speed with acceleration applied. Clamped to at most 4.0.
     * Speed <= 0.05 means it ends (returns 0.0).
     */
    @JvmStatic
    fun nextSpeed(speed: Double, acc: Double): Double {
        val s = speed + acc
        if (s <= 0.05) return 0.0
        return minOf(4.0, s)
    }

    /** Spreads `dir` into `count` directions according to `pattern` (fan or random). */
    @JvmStatic
    fun spread(dir: Vector, count: Int, degrees: Double, pattern: String, r: Random): List<Vector> {
        if (count <= 0) return listOf()
        val base = dir.clone().normalize()
        if (count == 1) return listOf(base)
        val out = ArrayList<Vector>(count)
        if ("random".equals(pattern, ignoreCase = true)) {
            val arbitrary = if (abs(base.x) < 0.9) Vector(1, 0, 0) else Vector(0, 1, 0)
            val u = base.clone().crossProduct(arbitrary).normalize()
            val v = base.clone().crossProduct(u).normalize()
            for (i in 0 until count) {
                val theta = r.nextDouble() * Math.toRadians(degrees)
                val phi = r.nextDouble() * 2 * Math.PI
                val coneDir = base.clone().multiply(cos(theta))
                    .add(u.clone().multiply(sin(theta) * cos(phi)))
                    .add(v.clone().multiply(sin(theta) * sin(phi)))
                out.add(coneDir.normalize())
            }
            return out
        }
        // Fan: symmetric around dir in the horizontal plane of the look
        return fan(base, count, degrees, out)
    }

    /**
     * The directions of `count` fragments (2026-11-03 spec §5), spread evenly over the
     * surface they may fly into: `sphere` every way, `dome` the upper half,
     * `cone` within half of `angleDegrees` of `facing`.
     */
    @JvmStatic
    fun burst(facing: Vector, count: Int, pattern: String, angleDegrees: Double, r: Random): List<Vector> {
        val axis = if ("cone" == pattern && facing.lengthSquared() >= 1e-9) facing.clone().normalize() else Vector(0, 1, 0)
        val maxTheta = when (pattern) {
            "sphere" -> Math.PI
            "cone" -> Math.toRadians(maxOf(0.0, minOf(180.0, angleDegrees)) / 2)
            else -> Math.PI / 2
        }
        val arbitrary = if (abs(axis.x) < 0.9) Vector(1, 0, 0) else Vector(0, 1, 0)
        val u = axis.clone().crossProduct(arbitrary).normalize()
        val v = axis.clone().crossProduct(u).normalize()
        val minCos = cos(maxTheta)
        val out = ArrayList<Vector>(maxOf(0, count))
        for (i in 0 until count) {
            val c = 1 - r.nextDouble() * (1 - minCos) // even over the cap, not bunched at its tip
            val s = sqrt(maxOf(0.0, 1 - c * c))
            val phi = r.nextDouble() * 2 * Math.PI
            out.add(axis.clone().multiply(c).add(u.clone().multiply(s * cos(phi))).add(v.clone().multiply(s * sin(phi))).normalize())
        }
        return out
    }

    private fun fan(base: Vector, count: Int, degrees: Double, out: MutableList<Vector>): List<Vector> {
        for (i in 0 until count) {
            val offsetDeg = (i - (count - 1) / 2.0) * degrees
            val rotated = if (abs(base.y) < 0.99) {
                base.clone().rotateAroundY(Math.toRadians(offsetDeg))
            } else {
                base.clone().rotateAroundZ(Math.toRadians(offsetDeg))
            }
            out.add(rotated.normalize())
        }
        return out
    }
}
