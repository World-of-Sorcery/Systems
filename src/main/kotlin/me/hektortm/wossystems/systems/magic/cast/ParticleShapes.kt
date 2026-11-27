package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.placeholder.Maths
import me.hektortm.wossystems.systems.magic.model.SpellNode
import org.bukkit.util.Vector
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The geometry of spell particles (wos-api `spellgraph`: the `particle_shape`
 * effect, the trails of projectiles and beams, the area patterns). Pure: points come out in
 * a local frame where y runs along the shape's axis and x / z across it; [frame]
 * turns that into the world.
 */
object ParticleShapes {

    private val GOLDEN = Math.PI * (3 - sqrt(5.0))

    /** The variables of a particle formula, in the order [point] passes them. */
    @JvmField
    val VARIABLES: Array<String> = arrayOf("i", "n", "p", "a", "t", "life", "r", "h")

    /** What one particle shape draws; formulas only for the shape "formula". */
    @JvmRecord
    data class Params(
        val shape: String, val points: Int, val radius: Double, val height: Double, val turns: Double, val strands: Int, val sides: Int,
        val x: Maths.Formula?, val y: Maths.Formula?, val z: Maths.Formula?,
        val spinDegrees: Double, val grow: String, val trace: Boolean,
    ) {
        companion object {
            /** @throws IllegalArgumentException when a formula can't be read (the API checks them, so only a bad hand edit) */
            @JvmStatic
            fun of(n: SpellNode): Params {
                val shape = n.str("shape")
                val formula = "formula" == shape
                return Params(shape, maxOf(1, n.integer("points")), n.num("radius"), n.num("height"), n.num("turns"),
                    maxOf(1, n.integer("strands")), maxOf(3, n.integer("sides")),
                    if (formula) Maths.compile(n.str("x"), *VARIABLES) else null,
                    if (formula) Maths.compile(n.str("y"), *VARIABLES) else null,
                    if (formula) Maths.compile(n.str("z"), *VARIABLES) else null,
                    n.num("spin"), n.str("grow"), "trace" == n.str("reveal"))
            }

            /** A plain shape without animation (the area patterns). */
            @JvmStatic
            fun plain(shape: String, points: Int, radius: Double, height: Double, turns: Double): Params =
                Params(shape, points, radius, height, turns, 1, 5, null, null, null, 0.0, "none", false)
        }
    }

    /**
     * The points of a shape at `t` seconds, `life` (0 to 1) through its
     * duration: each {x, y, z, p} with p its place along the shape (0 to 1, for colour
     * fades). Spin, grow and trace are applied; a point whose formula fails is left out.
     */
    @JvmStatic
    fun draw(s: Params, t: Double, life: Double): List<DoubleArray> {
        val n = s.points
        val shown = if (s.trace) ceil(n * maxOf(0.0, minOf(1.0, life))).toInt() else n
        val scale = when (s.grow) {
            "out" -> life
            "in" -> 1 - life
            "pulse" -> 0.75 + 0.25 * sin(2 * Math.PI * t)
            else -> 1.0
        }
        val spin = Math.toRadians(s.spinDegrees * t)
        val c = cos(spin)
        val sn = sin(spin)
        val out = ArrayList<DoubleArray>(shown)
        for (i in 0 until shown) {
            val q = point(s, i, t, life) ?: continue
            val x = q[0] * scale
            val y = q[1] * scale
            val z = q[2] * scale
            out.add(doubleArrayOf(x * c - z * sn, y, x * sn + z * c, along(i, n)))
        }
        return out
    }

    private fun along(i: Int, n: Int): Double = if (n > 1) i.toDouble() / (n - 1) else 0.0

    /** Point i of n in the local frame, or null when a formula can't be calculated. */
    @JvmStatic
    fun point(s: Params, i: Int, t: Double, life: Double): DoubleArray? {
        val n = s.points
        val p = along(i, n)
        val a = 2 * Math.PI * i / n
        val r = s.radius
        val h = s.height
        return when (s.shape) {
            "point" -> doubleArrayOf(0.0, 0.0, 0.0)
            "ring" -> doubleArrayOf(cos(a) * r, 0.0, sin(a) * r)
            "circle" -> {
                val d = r * sqrt((i + 0.5) / n)
                val g = i * GOLDEN
                doubleArrayOf(cos(g) * d, 0.0, sin(g) * d)
            }
            "sphere", "dome" -> {
                val y = if ("sphere" == s.shape) 1 - 2 * (i + 0.5) / n else (i + 0.5) / n
                val w = sqrt(maxOf(0.0, 1 - y * y))
                val g = i * GOLDEN
                doubleArrayOf(cos(g) * w * r, y * r, sin(g) * w * r)
            }
            "helix", "vortex" -> {
                val strands = s.strands
                val strand = i % strands
                val per = (n + strands - 1) / strands
                val q = if (per > 1) (i / strands).toDouble() / (per - 1) else 0.0
                val ang = 2 * Math.PI * (s.turns * q + strand.toDouble() / strands)
                val rr = if ("vortex" == s.shape) r * q else r
                doubleArrayOf(cos(ang) * rr, h * q, sin(ang) * rr)
            }
            "spiral" -> {
                val ang = 2 * Math.PI * s.turns * p
                doubleArrayOf(cos(ang) * r * p, 0.0, sin(ang) * r * p)
            }
            "line" -> doubleArrayOf(0.0, h * p, 0.0)
            "wave" -> doubleArrayOf(sin(2 * Math.PI * s.turns * p) * r, h * p, 0.0)
            "polygon", "star" -> outline(s, i, n)
            "cube" -> cubeEdge(r, i.toDouble() / n * CUBE_EDGES.size)
            "cone" -> {
                val base = (n + 1) / 2
                val k = i - base
                val per = maxOf(1, (n - base + 3) / 4)
                if (k < 0) {
                    doubleArrayOf(cos(2 * Math.PI * i / base) * r, 0.0, sin(2 * Math.PI * i / base) * r)
                } else {
                    val q = (k / 4 + 1).toDouble() / per
                    val ang = Math.PI / 2 * (k % 4)
                    doubleArrayOf(cos(ang) * r * (1 - q), h * q, sin(ang) * r * (1 - q))
                }
            }
            "heart" -> {
                val sn = sin(a)
                val y = 13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)
                doubleArrayOf(16 * sn * sn * sn * r / 16, y * r / 16, 0.0)
            }
            "formula" -> formulaPoint(s, doubleArrayOf(i.toDouble(), n.toDouble(), p, a, t, life, r, h))
            else -> null
        }
    }

    private fun formulaPoint(s: Params, vars: DoubleArray): DoubleArray? {
        val fx = s.x ?: return null
        val fy = s.y ?: return null
        val fz = s.z ?: return null
        return try {
            val x = fx.eval(*vars)
            val y = fy.eval(*vars)
            val z = fz.eval(*vars)
            if (!x.isFinite() || !y.isFinite() || !z.isFinite()) null else doubleArrayOf(x, y, z)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** The 12 edges of a cube, each from one corner to another (signs of x, y, z). */
    private val CUBE_EDGES: Array<Array<IntArray>> = arrayOf(
        arrayOf(intArrayOf(-1, -1, -1), intArrayOf(1, -1, -1)), arrayOf(intArrayOf(-1, 1, -1), intArrayOf(1, 1, -1)),
        arrayOf(intArrayOf(-1, -1, 1), intArrayOf(1, -1, 1)), arrayOf(intArrayOf(-1, 1, 1), intArrayOf(1, 1, 1)),
        arrayOf(intArrayOf(-1, -1, -1), intArrayOf(-1, 1, -1)), arrayOf(intArrayOf(1, -1, -1), intArrayOf(1, 1, -1)),
        arrayOf(intArrayOf(-1, -1, 1), intArrayOf(-1, 1, 1)), arrayOf(intArrayOf(1, -1, 1), intArrayOf(1, 1, 1)),
        arrayOf(intArrayOf(-1, -1, -1), intArrayOf(-1, -1, 1)), arrayOf(intArrayOf(1, -1, -1), intArrayOf(1, -1, 1)),
        arrayOf(intArrayOf(-1, 1, -1), intArrayOf(-1, 1, 1)), arrayOf(intArrayOf(1, 1, -1), intArrayOf(1, 1, 1)),
    )

    /** The point `u` edges along the cube of half side `r` (the whole part picks the edge). */
    private fun cubeEdge(r: Double, u: Double): DoubleArray {
        val e = minOf(CUBE_EDGES.size - 1, floor(u).toInt())
        val f = u - e
        val from = CUBE_EDGES[e][0]
        val to = CUBE_EDGES[e][1]
        return DoubleArray(3) { k -> (from[k] + (to[k] - from[k]) * f) * r }
    }

    /** A polygon (sides corners) or star (sides tips, inner corners at 40 %), the points spread along its outline. */
    private fun outline(s: Params, i: Int, n: Int): DoubleArray {
        val star = "star" == s.shape
        val corners = if (star) s.sides * 2 else s.sides
        val u = i.toDouble() / n * corners
        val c = floor(u).toInt()
        val f = u - c
        val from = corner(s, c, corners, star)
        val to = corner(s, c + 1, corners, star)
        return doubleArrayOf(from[0] + (to[0] - from[0]) * f, 0.0, from[1] + (to[1] - from[1]) * f)
    }

    private fun corner(s: Params, c: Int, corners: Int, star: Boolean): DoubleArray {
        val r = if (star && c % 2 == 1) s.radius * 0.4 else s.radius
        val ang = 2 * Math.PI * c / corners - Math.PI / 2
        return doubleArrayOf(cos(ang) * r, sin(ang) * r)
    }

    /**
     * The world directions of the local x, y (the axis) and z. Facing up: y is straight up
     * and z the horizontal look direction; facing the look: y is the look direction and z
     * as close to up as it can be.
     */
    @JvmStatic
    fun frame(dir: Vector, look: Boolean): Array<Vector> {
        val up = Vector(0, 1, 0)
        val d = if (dir.lengthSquared() < 1e-8) Vector(0, 0, 1) else dir.clone().normalize()
        if (!look) {
            val z = horizontal(d)
            return arrayOf(z.clone().crossProduct(up).normalize(), up, z)
        }
        var z = up.clone().subtract(d.clone().multiply(up.dot(d)))
        if (z.lengthSquared() < 1e-6) z = Vector(0, 0, 1).subtract(d.clone().multiply(d.z))
        z.normalize()
        return arrayOf(d.clone().crossProduct(z).normalize(), d, z)
    }

    /** The look direction flattened onto the ground (north when looking straight up or down). */
    @JvmStatic
    fun horizontal(dir: Vector): Vector {
        val h = dir.clone().setY(0)
        return if (h.lengthSquared() < 1e-8) Vector(0, 0, 1) else h.normalize()
    }

    /** Local point q placed at origin in the frame f. */
    @JvmStatic
    fun place(origin: Vector, f: Array<Vector>, x: Double, y: Double, z: Double): Vector =
        origin.clone().add(f[0].clone().multiply(x)).add(f[1].clone().multiply(y)).add(f[2].clone().multiply(z))

    /**
     * The trail particles at `at`, `distance` blocks along a path flying
     * `dir`: line one point, helix / double_helix winding around the path, rings a
     * ring of 12 when the path has just passed a whole block (`step`: the distance
     * since the last call).
     */
    @JvmStatic
    fun trail(pattern: String, at: Vector, dir: Vector, distance: Double, step: Double, radius: Double, turnsPerBlock: Double): List<Vector> {
        val out = ArrayList<Vector>()
        when (pattern) {
            "helix", "double_helix" -> {
                val f = frame(dir, true)
                val ang = 2 * Math.PI * turnsPerBlock * distance
                val strands = if ("double_helix" == pattern) 2 else 1
                for (k in 0 until strands) {
                    val a = ang + Math.PI * k
                    out.add(place(at, f, cos(a) * radius, 0.0, sin(a) * radius))
                }
            }
            "rings" -> {
                if (floor(distance) == floor(distance - step) && distance > step) return out
                val f = frame(dir, true)
                for (k in 0 until 12) {
                    val a = 2 * Math.PI * k / 12
                    out.add(place(at, f, cos(a) * radius, 0.0, sin(a) * radius))
                }
            }
            else -> out.add(at.clone())
        }
        return out
    }
}
