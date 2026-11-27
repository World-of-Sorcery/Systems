package me.hektortm.wossystems.systems.magic.cast

import org.bukkit.util.Vector
import kotlin.math.cos
import kotlin.math.sin

/** Push / pull and turn (magic spec §3.3), without the server. */
object Movement {

    /** Blocks per tick of motion per point of strength. */
    const val PER_STRENGTH: Double = 0.6

    /**
     * The motion a push gives: `strength` along the direction, plus `lift` up.
     * Away from / toward the caster or the point are flat (the lift raises them); the look
     * directions and the vector point anywhere. A direction of no length (pushing yourself
     * away from yourself) falls back to the caster's look, then south.
     */
    @JvmStatic
    fun push(
        direction: String, casterAt: Vector, targetAt: Vector, point: Vector, casterLook: Vector,
        targetLook: Vector, fixed: Vector, strength: Double, lift: Double,
    ): Vector {
        var dir = when (direction) {
            "toward_caster" -> casterAt.clone().subtract(targetAt).setY(0)
            "away_point" -> targetAt.clone().subtract(point).setY(0)
            "toward_point" -> point.clone().subtract(targetAt).setY(0)
            "caster_look" -> casterLook.clone()
            "target_look" -> targetLook.clone()
            "up" -> Vector(0, 1, 0)
            "vector" -> fixed.clone()
            else -> targetAt.clone().subtract(casterAt).setY(0) // away_caster
        }
        if (dir.lengthSquared() < 1e-6) dir = casterLook.clone()
        if (dir.lengthSquared() < 1e-6) dir = Vector(0, 0, 1)
        return dir.normalize().multiply(strength * PER_STRENGTH).add(Vector(0.0, lift, 0.0))
    }

    /** `v` no faster than `max` blocks per tick. */
    @JvmStatic
    fun cap(v: Vector, max: Double): Vector {
        val length = v.length()
        return if (length > max) v.clone().multiply(max / length) else v
    }

    /**
     * The point a turned entity looks at: the event's point, the caster's eyes, straight
     * behind it (`around`), or the direction of `yaw` / `pitch` (`set`;
     * Minecraft's angles: yaw 0 south, 90 west; pitch −90 up).
     */
    @JvmStatic
    fun lookPoint(to: String, eye: Vector, look: Vector, point: Vector, casterEye: Vector, yaw: Double, pitch: Double): Vector =
        when (to) {
            "caster" -> casterEye.clone()
            "around" -> eye.clone().subtract(look.clone().normalize())
            "set" -> {
                val y = Math.toRadians(yaw)
                val p = Math.toRadians(pitch)
                eye.clone().add(Vector(-sin(y) * cos(p), -sin(p), cos(y) * cos(p)))
            }
            else -> point.clone()
        }
}
