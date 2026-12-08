package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.cast.SpellRun.Ctx
import me.hektortm.wossystems.systems.magic.model.SpellNode
import org.bukkit.FluidCollisionMode
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.entity.LivingEntity
import org.bukkit.scheduler.BukkitRunnable
import org.bukkit.util.Vector
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.ceil

/** The bolt shapes of a cast: Projectile, Fragments and Change bolt. */
internal class SpellBolts(private val cast: SpellRun) {

    private val caster = cast.caster

    /**
     * Projectile (spec §3.3, more-nodes §4.1): `count` bolts spread around the look,
     * each a shape of its own. With `steer: redirect` one click turns all of them.
     */
    fun projectile(n: SpellNode, c: Ctx) {
        val count = maxOf(1, n.integer("count"))
        val launched = ArrayList<Bolt>()
        for (dir in Steering.spread(c.dir, count, n.num("spread"), n.str("spread_pattern"), ThreadLocalRandom.current())) {
            if (!cast.startShape(false)) break
            launched.add(launch(n, c, dir, n.num("speed")))
        }
        if (launched.isEmpty()) return
        SpellFx.sound(c.point, n.str("sound"), 1f, 1f)
        if ("redirect" == n.str("steer")) redirectOnClick(n, launched)
    }

    /**
     * Fragments (2026-11-03 spec §5): `count` bolts flying out from the point at once,
     * each at the speed give or take `speed_spread`. One shape; a cast flies at most
     * `max_fragments`.
     */
    fun fragments(n: SpellNode, c: Ctx) {
        if (!cast.startShape(false)) return
        val wanted = maxOf(1, n.integer("count"))
        val count = cast.budget.fragments(wanted)
        if (count < wanted) cast.overBudget("fragments")
        if (count == 0) return
        val r = ThreadLocalRandom.current()
        val speed = n.num("speed")
        val spread = n.num("speed_spread")
        for (dir in Steering.burst(c.dir, count, n.str("pattern"), n.num("angle"), r)) {
            launch(n, c, dir, maxOf(Bolt.MIN_SPEED, speed * (1 + (r.nextDouble() * 2 - 1) * spread)))
        }
        SpellFx.sound(c.point, n.str("sound"), 1f, 1f)
    }

    /** Change bolt (2026-11-03 spec §6): changes the bolt this event is of from now on; nothing once it has ended. */
    fun change(n: SpellNode, c: Ctx) {
        val b = c.bolt ?: return
        if (!b.isActive()) return
        val gravity = when (n.str("gravity")) {
            "on" -> true
            "off" -> false
            else -> null
        }
        b.change(
            n.num("speed"), n.num("speed_factor"), if ("set" == n.str("acceleration_mode")) n.num("acceleration") else null, gravity,
            n.str("range_mode"), n.num("extra_range"), n.num("size"), n.integer("pierce"), n.integer("redirects"),
        )
        val particle = n.str("particle")
        val color = n.str("color")
        if (particle.isBlank() && color.isBlank()) return
        val old = b.trailLook()
        val id = particle.ifBlank { old?.id ?: return } // a colour alone for a bolt without a trail
        val look = cast.trailLook(id, if (color.isBlank() && old != null) old.color else color)
        b.trail(look, SpellFx.brush(look))
    }

    /**
     * One click listener for the bolts of one projectile node: a click turns each that still
     * obeys toward the aim point (at once, or by turn_rate each tick) and runs on_redirect there.
     */
    private fun redirectOnClick(n: SpellNode, bolts: List<Bolt>) {
        val aimRange = n.num("aim_range")
        val atOnce = n.num("turn_rate") <= 0
        cast.services.clicks.add(caster.uniqueId, object : ClickRouter.Listener {
            override fun live(): Boolean = caster.isOnline && bolts.any { it.canRedirect() }

            override fun click(): Boolean {
                val aim = Aim.of(caster, aimRange).point.toVector()
                for (b in bolts) {
                    if (!b.canRedirect()) continue
                    val toward = aim.clone().subtract(b.at().toVector())
                    if (atOnce) {
                        b.redirect(toward)
                    } else {
                        b.consumeRedirect()
                        b.aimAt(aim)
                    }
                    val facing = if (toward.lengthSquared() < 1.0E-9) b.vel().clone() else toward
                    cast.run(n.children("on_redirect"), Ctx.of(b.at().clone(), facing, null, caster, b.ticks() / 20.0).withBolt(b))
                }
                return bolts.none { it.canRedirect() }
            }
        })
    }

    /**
     * One bolt flying from the context's point along [dir] at [speed]: a projectile's (all
     * its fields) or a fragment's (the fields it lacks read as off / 0). Range, size, pierce,
     * gravity, acceleration and trail live on the bolt: Change bolt may change them.
     */
    private fun launch(n: SpellNode, c: Ctx, dir: Vector, speed: Double): Bolt {
        val comesBack = n.bool("return")
        val throughBlocks = n.bool("through_blocks")
        val pattern = n.str("trail").ifBlank { "line" }
        val trailRadius = n.num("trail_radius")
        val trailTurns = n.num("trail_turns")
        val flight = n.children("on_flight")
        val steer = n.str("steer")
        val turnRate = n.num("turn_rate")
        val aimRange = n.num("aim_range")
        val vel = dir.clone().normalize().multiply(speed)
        val bolt = Bolt(c.point, vel, if ("redirect" == steer) n.integer("redirects") else 0, n.integer("bounces"))
            .flight(n.num("range"), n.num("size"), n.integer("pierce"), n.bool("gravity"), n.num("acceleration"))
            .redirectable("redirect" == steer)
        val look = cast.trailLook(n)
        bolt.trail(look, look?.let { SpellFx.brush(it) })
        val homing = if ("home" == steer) homeTarget(n.str("home_on"), bolt.at(), vel, bolt.range()) else null
        val barriers = cast.services.barriers
        val owner = caster.uniqueId
        object : BukkitRunnable() {
            /** Stops the bolt without running anything. */
            private fun stop() {
                bolt.end()
                cancel()
            }

            /** Stops the bolt and runs on_end where it is. */
            private fun ends() {
                stop()
                cast.run(n.children("on_end"), cast.eventAt(c, bolt.at().clone(), null))
            }

            /** Where a returning bolt flies to: the caster's middle. */
            private fun home(): Vector = SpellRun.middle(caster)

            /** Where the bolt should turn to this tick, or null to fly on. */
            private fun desired(w: World): Vector? {
                val here = bolt.at().toVector()
                if (bolt.returning()) return home().subtract(here)
                return when (steer) {
                    "redirect" -> bolt.aimAt()?.clone()?.subtract(here)
                    "follow" -> Aim.of(caster, aimRange).point.toVector().subtract(here)
                    "home" -> if (homing == null || !homing.isValid || homing.world !== w) null else SpellRun.middle(homing).subtract(here)
                    else -> null
                }
            }

            override fun run() {
                val w = bolt.at().world
                if (!caster.isOnline || bolt.incTicks() > MAX_TICKS || w == null) {
                    stop()
                    return
                }
                if (bolt.returning() && caster.world !== w) {
                    ends()
                    return
                }
                if (bolt.acceleration() != 0.0 && bolt.vel().lengthSquared() > 1.0E-12) {
                    val next = Steering.nextSpeed(bolt.vel().length(), bolt.acceleration())
                    if (next <= 0) {
                        ends()
                        return
                    }
                    bolt.setVel(bolt.vel().clone().normalize().multiply(next))
                }
                val desired = desired(w)
                if (desired != null) {
                    bolt.setVel(Steering.turnToward(bolt.vel(), desired, if (bolt.returning()) 0.0 else turnRate))
                    if (bolt.aimAt() != null && bolt.vel().angle(desired) < 0.01) bolt.aimAt(null) // faces it now
                }
                val steps = maxOf(1, ceil(bolt.vel().length() / SpellRun.STEP).toInt())
                val step = bolt.vel().clone().multiply(1.0 / steps)
                for (i in 0 until steps) {
                    val from = bolt.at().toVector()
                    val before = bolt.travelled()
                    bolt.at().add(step)
                    bolt.addTravelled(step.length())
                    if (barriers.stops(w, owner, bolt.at().toVector())) { // another caster's barrier: a fizzle, nothing runs
                        SpellFx.sound(bolt.at(), "minecraft:block.fire.extinguish", 0.6f, 1.4f)
                        SpellFx.particle(bolt.at(), "minecraft:smoke", "", 6, 0.1)
                        stop()
                        return
                    }
                    if (bolt.returning() && bolt.at().toVector().distanceSquared(home()) <= 1) {
                        ends()
                        return
                    }
                    if (bolt.travelled() > bolt.range()) {
                        if (comesBack && !bolt.returning()) {
                            bolt.startReturn() // turns back next tick
                            break
                        }
                        ends()
                        return
                    }
                    val b = bolt.at().block
                    if (!throughBlocks && !b.isPassable) {
                        val hitAt = bolt.at().clone().subtract(step.clone().multiply(0.5))
                        if (bolt.bounce()) {
                            cast.touch(cast.services.locks.at(b))
                            bolt.at().x = from.x
                            bolt.at().y = from.y
                            bolt.at().z = from.z
                            bolt.setVel(Steering.reflect(bolt.vel(), faceNormal(w, from, step)))
                            cast.run(n.children("on_bounce"), Ctx.of(hitAt, bolt.vel().clone(), null, caster, bolt.ticks() / 20.0).withBolt(bolt))
                            break
                        }
                        stop()
                        cast.hitBlock(n, b, hitAt, c)
                        return
                    }
                    if (!b.type.isAir) cast.touch(cast.services.locks.at(b)) // a button, a torch …: it flies on
                    bolt.trail()?.let { drawTrail(it, pattern, from, step, before, trailRadius, trailTurns, w) }
                    val size = bolt.size()
                    for (e in w.getNearbyEntities(bolt.at(), size, size, size)) {
                        if (e !is LivingEntity || !bolt.hit().add(e.uniqueId)) continue
                        cast.touchNpc(e)
                        if (!HitRules.shapeHits(e === caster, SpellRun.isNpc(e), false)) continue
                        val last = bolt.pierced() >= bolt.pierce()
                        if (last) stop() // before its events, so Change bolt there changes nothing
                        cast.hitEntity(n, e, c, if (last) null else bolt)
                        bolt.incPierced()
                        if (last || !bolt.isActive()) return
                    }
                }
                if (flight.isNotEmpty()) {
                    cast.run(flight, Ctx.of(bolt.at().clone(), bolt.vel().clone(), null, caster, bolt.ticks() / 20.0).withBolt(bolt))
                }
                if (bolt.gravity()) bolt.vel().y = bolt.vel().y - 0.05
            }
        }.runTaskTimer(cast.plugin, 0L, 1L)
        return bolt
    }

    /** The entity a homing bolt locks onto at launch, or null (it flies straight). */
    private fun homeTarget(on: String, from: Location, dir: Vector, range: Double): LivingEntity? {
        if ("aimed" == on) {
            val e = Aim.of(caster, range).entity
            return if (e != null && cast.mayLockOn(e)) e else null
        }
        val w = from.world ?: return null
        var best: LivingEntity? = null
        var bestD = Double.MAX_VALUE
        for (e in w.getNearbyEntities(from, range, range, range)) {
            if (e !is LivingEntity || !cast.mayLockOn(e)) continue
            val to = SpellRun.middle(e).subtract(from.toVector())
            val d = to.length()
            if (d > range || d < 1.0E-6 || Math.toDegrees(dir.angle(to).toDouble()) > HOME_CONE_DEGREES) continue
            if (d < bestD) {
                bestD = d
                best = e
            }
        }
        return best
    }

    private companion object {
        /** A bolt flies at most a minute. */
        const val MAX_TICKS = 20 * 60

        /** Half the opening of the cone a `home_on: nearest` bolt looks in. */
        const val HOME_CONE_DEGREES = 45.0

        /** The outward face of the block a step from [from] ran into; straight back when it can't be read. */
        fun faceNormal(w: World, from: Vector, step: Vector): Vector {
            val face = w.rayTraceBlocks(from.toLocation(w), step, step.length() + 0.5, FluidCollisionMode.NEVER, true)?.hitBlockFace
            return face?.direction ?: step.clone().multiply(-1)
        }

        /**
         * The trail over one stretch of a path ([from], moving [step]): one particle at its
         * end for a line, every [SpellRun.TRAIL_STEP] blocks for the winding patterns.
         */
        fun drawTrail(
            brush: SpellFx.Brush, pattern: String, from: Vector, step: Vector, travelled: Double, radius: Double, turns: Double, w: World,
        ) {
            val length = step.length()
            val line = "line" == pattern
            val parts = if (line) 1 else maxOf(1, ceil(length / SpellRun.TRAIL_STEP).toInt())
            for (j in 1..parts) {
                val f = j.toDouble() / parts
                val p = from.clone().add(step.clone().multiply(f))
                for (v in ParticleShapes.trail(pattern, p, step, travelled + length * f, length / parts, radius, turns)) {
                    brush.draw(v.toLocation(w), 0.0, 1, if (line) 0.02 else 0.0)
                }
            }
        }
    }
}
