package me.hektortm.wossystems.systems.magic.cast

import org.bukkit.util.Vector
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** The pure maths of the flow nodes: Move, Random and Check (more-nodes spec §4.2). */
object Placement {

    /** The part a Place at value names: `feet`, `head`, else `body` (also for `point`). */
    @JvmStatic
    fun bodyPart(at: String): String = when {
        at.endsWith("_feet") -> "feet"
        at.endsWith("_head") -> "head"
        else -> "body"
    }

    /** Where `point` ends up after moving along the flat facing; right is the facing turned clockwise seen from above. */
    @JvmStatic
    fun offset(point: Vector, facing: Vector, forward: Double, up: Double, right: Double): Vector {
        var fx = facing.x
        var fz = facing.z
        val len = sqrt(fx * fx + fz * fz)
        if (len < 1.0E-6) { // looking straight up or down: no flat direction, use south
            fx = 0.0
            fz = 1.0
        } else {
            fx /= len
            fz /= len
        }
        return point.clone().add(Vector(fx * forward - fz * right, up, fz * forward + fx * right))
    }

    /** The facing a Move node leaves behind; a mode that needs a missing target keeps the facing. */
    @JvmStatic
    fun facing(mode: String, keep: Vector, casterLook: Vector, point: Vector, caster: Vector, target: Vector?, r: Random): Vector =
        when (mode) {
            "caster_look" -> casterLook.clone()
            "up" -> Vector(0, 1, 0)
            "down" -> Vector(0, -1, 0)
            "toward_caster" -> unitOr(caster.clone().subtract(point), keep)
            "away_caster" -> unitOr(point.clone().subtract(caster), keep)
            "toward_target" -> if (target == null) keep.clone() else unitOr(target.clone().subtract(point), keep)
            "random" -> randomUnit(r)
            else -> keep.clone()
        }

    /** `pick` distinct indices out of `size`, all of them when `pick` is not smaller. */
    @JvmStatic
    fun pick(pick: Int, size: Int, r: Random): IntArray {
        val all = MutableList(size) { it }
        all.shuffle(r)
        return all.subList(0, minOf(pick, size)).toIntArray()
    }

    /** `below` / `above`: whether `value` is on that side of `limit`. */
    @JvmStatic
    fun compare(compare: String, value: Double, limit: Double): Boolean = if ("above" == compare) value > limit else value < limit

    private fun unitOr(v: Vector, fallback: Vector): Vector = if (v.lengthSquared() < 1.0E-12) fallback.clone() else v.normalize()

    private fun randomUnit(r: Random): Vector {
        val y = r.nextDouble() * 2 - 1
        val a = r.nextDouble() * Math.PI * 2
        val flat = sqrt(1 - y * y)
        return Vector(flat * cos(a), y, flat * sin(a))
    }
}
