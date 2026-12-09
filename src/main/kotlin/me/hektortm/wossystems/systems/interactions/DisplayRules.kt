package me.hektortm.wossystems.systems.interactions

import me.hektortm.wossystems.systems.interactions.DisplaySettings.Kind
import me.hektortm.wossystems.systems.interactions.DisplaySettings.Vec3
import java.util.Locale
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The server-free rules of interaction displays: rotation maths, where an
 * animated display is at a given tick, how often it needs a new keyframe, and
 * the touch box. Unit-tested in `DisplayRulesTest`.
 */
object DisplayRules {

    /** A rotation as the client wants it: x, y, z, w. */
    data class Quat(val x: Float, val y: Float, val z: Float, val w: Float) {
        companion object {
            val IDENTITY = Quat(0f, 0f, 0f, 1f)
        }
    }

    /** What changes while a display is animated: its translation and left rotation. */
    data class Pose(val translation: Vec3, val leftRotation: Quat)

    /** An axis-aligned box, by its lowest and highest corner. */
    data class Box(val minX: Double, val minY: Double, val minZ: Double, val maxX: Double, val maxY: Double, val maxZ: Double) {
        fun overlaps(o: Box): Boolean =
            minX < o.maxX && maxX > o.minX &&
                minY < o.maxY && maxY > o.minY &&
                minZ < o.maxZ && maxZ > o.minZ

        /**
         * How far along [dir] (any length) a line of sight from [from] enters the box: 0 when it
         * starts inside, null when it misses or enters beyond [max] blocks.
         */
        fun rayHit(from: Vec3, dir: Vec3, max: Double): Double? {
            val len = sqrt(dir.x * dir.x + dir.y * dir.y + dir.z * dir.z)
            if (len == 0.0 || !len.isFinite()) return null
            var near = 0.0
            var far = max
            for ((o, d, lo, hi) in listOf(
                Slab(from.x, dir.x / len, minX, maxX),
                Slab(from.y, dir.y / len, minY, maxY),
                Slab(from.z, dir.z / len, minZ, maxZ),
            )) {
                if (d == 0.0) {
                    if (o < lo || o > hi) return null
                    continue
                }
                var t1 = (lo - o) / d
                var t2 = (hi - o) / d
                if (t1 > t2) t1 = t2.also { t2 = t1 }
                near = maxOf(near, t1)
                far = minOf(far, t2)
                if (near > far) return null
            }
            return near
        }

        private data class Slab(val origin: Double, val dir: Double, val lo: Double, val hi: Double)
    }

    /** Where an interaction's displays stand from: an NPC's feet, or the bound block's centre. */
    fun anchor(npc: Boolean, x: Double, y: Double, z: Double): Vec3 =
        if (npc) Vec3(x, y, z) else Vec3(floor(x) + 0.5, floor(y) + 0.5, floor(z) + 0.5)

    // ── rotation ───────────────────────────────────────────────────────────────

    /** A turn of `degrees` around one axis ('x', 'y' or 'z'). */
    fun turn(axis: Char, degrees: Double): Quat {
        val half = Math.toRadians(degrees) / 2
        val s = sin(half).toFloat()
        val c = cos(half).toFloat()
        if (axis == 'x') return Quat(s, 0f, 0f, c)
        if (axis == 'z') return Quat(0f, 0f, s, c)
        return Quat(0f, s, 0f, c)
    }

    /** The rotation "first b, then a". */
    fun multiply(a: Quat, b: Quat): Quat = Quat(
        a.w * b.x + a.x * b.w + a.y * b.z - a.z * b.y,
        a.w * b.y - a.x * b.z + a.y * b.w + a.z * b.x,
        a.w * b.z + a.x * b.y - a.y * b.x + a.z * b.w,
        a.w * b.w - a.x * b.x - a.y * b.y - a.z * b.z,
    )

    /** Degrees around x, y and z (applied in that order) as one rotation. */
    fun fromDegrees(deg: Vec3): Quat = multiply(turn('z', deg.z), multiply(turn('y', deg.y), turn('x', deg.x)))

    // ── animation ──────────────────────────────────────────────────────────────

    /**
     * Ticks between two keyframes, 0 for a display that is not animated. The
     * client moves smoothly from one keyframe to the next; a spin must stay well
     * under half a turn per keyframe (a rotation is interpolated the short way)
     * and a bob needs enough keyframes to look like a wave. Always even, because
     * the animation task runs every second tick.
     */
    fun keyframeInterval(s: DisplaySettings): Int {
        if (!s.animated()) return 0
        var interval = 10
        if (s.spin.enabled) interval = minOf(interval, s.spin.periodTicks / 4)
        if (s.bob.enabled) interval = minOf(interval, s.bob.periodTicks / 8)
        return maxOf(2, interval - interval % 2)
    }

    /** Translation and left rotation of a display at a server tick. */
    fun poseAt(s: DisplaySettings, tick: Long): Pose {
        var t = s.translation
        if (s.bob.enabled) {
            val phase = 2 * Math.PI * Math.floorMod(tick, s.bob.periodTicks.toLong()) / s.bob.periodTicks
            t = Vec3(t.x, t.y + s.bob.height / 2 * sin(phase), t.z)
        }
        var left = fromDegrees(s.leftRotationDeg)
        if (s.spin.enabled) {
            val angle = 360.0 * Math.floorMod(tick, s.spin.periodTicks.toLong()) / s.spin.periodTicks
            left = multiply(turn(s.spin.axis, if (s.spin.reverse) -angle else angle), left)
        }
        return Pose(t, left)
    }

    // ── touch ──────────────────────────────────────────────────────────────────

    /**
     * The box a player must walk into or click, for a display whose entity is at x, y, z.
     * It is centred on the resting model: the entity position plus the
     * translation, and for a block (drawn from its corner) plus half its size.
     */
    fun touchBox(s: DisplaySettings, x: Double, y: Double, z: Double): Box {
        val t = s.translation
        var cx = x + t.x
        var cy = y + t.y
        var cz = z + t.z
        if (s.kind == Kind.BLOCK) {
            cx += s.scale.x / 2
            cy += s.scale.y / 2
            cz += s.scale.z / 2
        }
        val w = s.touch.width / 2
        val h = s.touch.height / 2
        return Box(cx - w, cy - h, cz - w, cx + w, cy + h, cz + w)
    }

    /**
     * Keeps track of who is inside which box. Returns true only at the moment of
     * walking in: staying inside does not count again, leaving resets it.
     */
    fun entered(inside: MutableSet<String>, key: String, overlapping: Boolean): Boolean {
        if (!overlapping) {
            inside.remove(key)
            return false
        }
        return inside.add(key)
    }

    // ── values the client wants as numbers ─────────────────────────────────────

    /** Block and sky light (0–15 each) packed the way the client reads a brightness override. */
    fun packBrightness(block: Int, sky: Int): Int = (block shl 4) or (sky shl 20)

    fun billboard(name: String): Byte = when (name.lowercase(Locale.ROOT)) {
        "vertical" -> 1
        "horizontal" -> 2
        "center" -> 3
        else -> 0
    }

    /** Minecraft's item display modes, in the order of their ids. */
    private val ITEM_DISPLAYS = arrayOf(
        "none", "thirdperson_lefthand", "thirdperson_righthand", "firstperson_lefthand",
        "firstperson_righthand", "head", "gui", "ground", "fixed",
    )

    fun itemDisplay(name: String): Byte {
        for (i in ITEM_DISPLAYS.indices) {
            if (ITEM_DISPLAYS[i].equals(name, ignoreCase = true)) return i.toByte()
        }
        return 0
    }
}
