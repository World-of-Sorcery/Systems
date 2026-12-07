package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.cast.SpellRun.Ctx
import me.hektortm.wossystems.systems.magic.model.SpellNode
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.LivingEntity
import org.bukkit.scheduler.BukkitRunnable
import org.bukkit.util.Vector
import java.util.UUID
import java.util.function.Predicate
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** The lasting shapes of a cast: Area and Orbit (they tick, may stop other casters' bolts). */
internal class SpellAreas(private val cast: SpellRun) {

    private val caster = cast.caster

    fun area(n: SpellNode, c: Ctx) {
        if (!cast.startShape(true)) return
        val w = c.point.world ?: return
        val followCaster = "caster" == n.str("center")
        val form = n.str("form")
        val radius = n.num("radius")
        val height = n.num("height")
        val width = n.num("width")
        val duration = n.num("duration")
        val hitsCaster = n.bool("hits_caster")
        val pattern = n.str("pattern")
        val particle = n.str("particle")
        val color = cast.color(n.str("color"))
        val cap = cast.spell.catalog.limits.areaEntitiesPerTick
        val fixed = c.point.clone()
        // Where it is and which way a wall stands: around the caster it follows them and their look.
        val centerNow = { if (followCaster) caster.location else fixed }
        val facingNow = { if (followCaster) caster.location.direction else c.dir }
        val isIn = Predicate<Vector> { p -> inForm(form, centerNow().toVector(), facingNow(), radius, height, width, p) }
        val reach = if ("sphere" == form) radius else maxOf(radius, width / 2, height) + 1
        val barrier = if (n.bool("stops_spells")) cast.services.barriers.add(w, caster.uniqueId, isIn) else null
        if (duration <= 0) {
            val center = centerNow()
            drawForm(form, center, facingNow(), radius, height, width, pattern, particle, color)
            cast.touchLocksIn(center, isIn, reach)
            for (e in inside(center, isIn, reach, hitsCaster, cap)) cast.run(n.children("on_enter"), cast.eventAt(c, center.clone(), e))
            cast.run(n.children("on_end"), cast.eventAt(c, center.clone(), null))
            // an instant area stops bolts for one tick
            if (barrier != null) Bukkit.getScheduler().runTaskLater(cast.plugin, Runnable { barrier.remove() }, 1L)
            return
        }
        val pulseTicks = maxOf(1, Math.round(n.num("interval") * 20).toInt())
        val lifeTicks = Math.round(duration * 20).toInt()
        val entered = HashSet<UUID>()
        object : BukkitRunnable() {
            var age = 0

            override fun run() {
                if (!caster.isOnline) {
                    cancel()
                    barrier?.remove()
                    return
                }
                val center = centerNow()
                if (age >= lifeTicks) {
                    cancel()
                    barrier?.remove()
                    cast.run(n.children("on_end"), cast.eventAt(c, center.clone(), null))
                    return
                }
                if (age % 5 == 0) drawForm(form, center, facingNow(), radius, height, width, pattern, particle, color)
                if (age % pulseTicks == 0) {
                    cast.touchLocksIn(center, isIn, reach)
                    val inNow = inside(center, isIn, reach, hitsCaster, cap)
                    for (e in inNow) {
                        if (entered.add(e.uniqueId)) cast.run(n.children("on_enter"), cast.eventAt(c, center.clone(), e))
                    }
                    for (e in inNow) cast.run(n.children("on_tick"), cast.eventAt(c, center.clone(), e))
                }
                age++
            }
        }.runTaskTimer(cast.plugin, 0L, 1L)
    }

    /**
     * Orbit (more-nodes §4.3): orbs circling the caster or the target, each hitting what it
     * touches (again after `rehit` seconds, or once); with stops_spells they end other
     * casters' bolts. on_end at the middle when it ends.
     */
    fun orbit(n: SpellNode, c: Ctx) {
        if (!cast.startShape(false)) return
        val w = c.point.world ?: return
        val orbs = maxOf(1, n.integer("orbs"))
        val radius = n.num("radius")
        val height = n.num("height")
        val speed = n.num("speed")
        val size = n.num("size")
        val life = Math.round(n.num("duration") * 20).toInt()
        val rehit = Math.round(n.num("rehit") * 20)
        val around: LivingEntity? = if ("target" == n.str("around")) c.target else caster
        val brush = cast.trailBrush(n)
        var center = c.point.toVector()
        val points = arrayOfNulls<Vector>(orbs)
        val lastHit = HashMap<UUID, Int>()
        val stopR2 = (size + 0.3) * (size + 0.3)
        val barrier = if (!n.bool("stops_spells")) null else cast.services.barriers.add(w, caster.uniqueId) { p ->
            points.any { it != null && it.distanceSquared(p) <= stopR2 }
        }
        object : BukkitRunnable() {
            var age = 0

            override fun run() {
                if (!caster.isOnline || age > life) {
                    cancel()
                    barrier?.remove()
                    if (caster.isOnline) cast.run(n.children("on_end"), cast.eventAt(c, center.toLocation(w), null))
                    return
                }
                if (around != null && around.isValid && around.world === w) center = around.location.toVector()
                val angle = speed * age / 20.0
                for (i in 0 until orbs) {
                    val p = Geometry.orbitPoint(center, radius, height, angle, i, orbs)
                    points[i] = p
                    val at = p.toLocation(w)
                    brush?.draw(at, 0.0, 1, 0.0)
                    for (e in w.getNearbyEntities(at, size, size, size)) {
                        if (e !is LivingEntity) continue
                        cast.touchNpc(e)
                        if (!HitRules.shapeHits(e === caster, SpellRun.isNpc(e), false)) continue
                        val last = lastHit[e.uniqueId]
                        if (last != null && (rehit <= 0 || age - last < rehit)) continue
                        lastHit[e.uniqueId] = age
                        cast.hitEntity(n, e, c)
                    }
                }
                age++
            }
        }.runTaskTimer(cast.plugin, 0L, 1L)
    }

    /** The living entities whose feet are [isIn] the area (at most [cap]); [reach]: blocks around the centre to look. */
    private fun inside(center: Location, isIn: Predicate<Vector>, reach: Double, hitsCaster: Boolean, cap: Int): List<LivingEntity> {
        val out = ArrayList<LivingEntity>()
        val w = center.world ?: return out
        for (e in w.getNearbyEntities(center, reach, reach, reach)) {
            if (out.size >= cap) break
            if (e !is LivingEntity || !isIn.test(e.location.toVector())) continue
            if (HitRules.shapeHits(e === caster, SpellRun.isNpc(e), hitsCaster)) out.add(e)
        }
        return out
    }

    private companion object {
        /** Whether [p] is inside an area of this form standing on [center]. */
        fun inForm(form: String, center: Vector, facing: Vector, radius: Double, height: Double, width: Double, p: Vector): Boolean =
            when (form) {
                "cylinder" -> Geometry.inCylinder(center, radius, height, p)
                "wall" -> Geometry.inWall(center, facing, width, height, p)
                else -> p.distanceSquared(center) <= radius * radius
            }

        /** A sphere is drawn by its pattern; a cylinder as its two rings and a few posts, a wall as a grid of its face (pattern none: nothing). */
        fun drawForm(
            form: String, center: Location, facing: Vector, radius: Double, height: Double, width: Double,
            pattern: String, particle: String, color: String,
        ) {
            if ("sphere" == form) {
                drawSphere(center, radius, pattern, particle, color)
                return
            }
            if (particle.isBlank() || "none" == pattern) return
            val brush = SpellFx.brush(SpellFx.Look(particle, color, "", 1.1f, "", 0.0)) ?: return
            if ("cylinder" == form) {
                val points = minOf(48.0, maxOf(12.0, radius * 8)).toInt()
                for (i in 0 until points) {
                    val a = Math.PI * 2 * i / points
                    brush.draw(center.clone().add(cos(a) * radius, 0.1, sin(a) * radius), 0.0, 1, 0.0)
                    brush.draw(center.clone().add(cos(a) * radius, height, sin(a) * radius), 0.0, 1, 0.0)
                }
                for (k in 0 until 8) {
                    val a = Math.PI * 2 * k / 8
                    var y = 0.5
                    while (y < height) {
                        brush.draw(center.clone().add(cos(a) * radius, y, sin(a) * radius), 0.0, 1, 0.0)
                        y += 0.5
                    }
                }
                return
            }
            val along = ParticleShapes.horizontal(facing)
            val across = Vector(-along.z, 0.0, along.x)
            val step = maxOf(0.5, sqrt(width * height / 120))
            var s = -width / 2
            while (s <= width / 2 + 1.0E-9) {
                var y = 0.0
                while (y <= height + 1.0E-9) {
                    brush.draw(center.clone().add(across.clone().multiply(s)).add(0.0, y, 0.0), 0.0, 1, 0.0)
                    y += step
                }
                s += step
            }
        }

        /** A sphere area: a filled disc, or a ring / sphere / dome / spiral of particles. */
        fun drawSphere(center: Location, radius: Double, pattern: String, particle: String, color: String) {
            if (particle.isBlank() || "none" == pattern) return
            val brush = SpellFx.brush(SpellFx.Look(particle, color, "", 1.1f, "", 0.0)) ?: return
            if ("filled" == pattern) {
                val points = minOf(40.0, maxOf(6.0, radius * radius * 2)).toInt()
                for (i in 0 until points) {
                    val a = Math.random() * Math.PI * 2
                    val d = sqrt(Math.random()) * radius
                    brush.draw(center.clone().add(cos(a) * d, 0.1, sin(a) * d), 0.0, 1, 0.0)
                }
                return
            }
            val shape = when (pattern) {
                "sphere" -> ParticleShapes.Params.plain("sphere", minOf(120.0, maxOf(20.0, radius * radius * 8)).toInt(), radius, 0.0, 0.0)
                "dome" -> ParticleShapes.Params.plain("dome", minOf(80.0, maxOf(12.0, radius * radius * 5)).toInt(), radius, 0.0, 0.0)
                "spiral" -> ParticleShapes.Params.plain("spiral", minOf(60.0, maxOf(12.0, radius * 12)).toInt(), radius, 0.0, 3.0)
                else -> ParticleShapes.Params.plain("ring", minOf(48.0, maxOf(12.0, radius * 8)).toInt(), radius, 0.0, 0.0)
            }
            for (q in ParticleShapes.draw(shape, 0.0, 1.0)) brush.draw(center.clone().add(q[0], q[1] + 0.1, q[2]), 0.0, 1, 0.0)
        }
    }
}
