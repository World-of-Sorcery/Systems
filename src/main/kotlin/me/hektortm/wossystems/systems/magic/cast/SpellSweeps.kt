package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.cast.SpellRun.Ctx
import me.hektortm.wossystems.systems.magic.model.SpellNode
import org.bukkit.Bukkit
import org.bukkit.FluidCollisionMode
import org.bukkit.World
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.util.BoundingBox
import org.bukkit.util.Vector
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** The shapes of a cast that hit at once along their reach: Beam, Cone and Chain. */
internal class SpellSweeps(private val cast: SpellRun) {

    private val caster = cast.caster

    fun beam(n: SpellNode, c: Ctx) {
        if (!cast.startShape(false)) return
        val w = c.point.world ?: return
        val range = n.num("range")
        val width = n.num("width")
        val start = c.point.toVector()
        val dir = c.dir.clone().normalize()
        val block = w.rayTraceBlocks(c.point, dir, range, FluidCollisionMode.NEVER, true)
        val length = block?.hitPosition?.distance(start) ?: range
        val brush = cast.trailBrush(n)
        if (brush != null) {
            val pattern = n.str("trail")
            val line = "line" == pattern
            val step = if (line) 0.3 else SpellRun.TRAIL_STEP
            var d = 0.0
            while (d <= length) {
                val p = start.clone().add(dir.clone().multiply(d))
                for (v in ParticleShapes.trail(pattern, p, dir, d, step, n.num("trail_radius"), n.num("trail_turns"))) {
                    brush.draw(v.toLocation(w), 0.0, 1, if (line) 0.01 else 0.0)
                }
                d += step
            }
        }
        val end = start.clone().add(dir.clone().multiply(length))
        val box = BoundingBox.of(start, end).expand(width + 2)
        val hits = ArrayList<LivingEntity>()
        for (e in w.getNearbyEntities(box)) {
            if (e !is LivingEntity || e.boundingBox.clone().expand(width).rayTrace(start, dir, length) == null) continue
            cast.touchNpc(e)
            if (HitRules.shapeHits(e === caster, SpellRun.isNpc(e), false)) hits.add(e)
        }
        var d = 0.0
        while (d < length) {
            val b = start.clone().add(dir.clone().multiply(d)).toLocation(w).block
            if (!b.type.isAir) cast.touch(cast.services.locks.at(b))
            d += SpellRun.STEP
        }
        hits.sortBy { it.location.toVector().distanceSquared(start) }
        for (e in hits) cast.hitEntity(n, e, c)
        val hitBlock = block?.hitBlock
        if (block != null && hitBlock != null) {
            cast.hitBlock(n, hitBlock, block.hitPosition.toLocation(w), c)
        } else {
            cast.run(n.children("on_end"), cast.eventAt(c, end.toLocation(w), null))
        }
    }

    /**
     * Cone (more-nodes §4.3): at once, every entity inside it that its tip can see, nearest
     * first; then on_end at the middle of its far end.
     */
    fun cone(n: SpellNode, c: Ctx) {
        if (!cast.startShape(false)) return
        val w = c.point.world ?: return
        val range = n.num("range")
        val angle = n.num("angle")
        val apex = c.point.toVector()
        val axis = c.dir.clone().normalize()
        val brush = cast.trailBrush(n)
        if (brush != null) {
            val half = Math.toRadians(angle / 2)
            val frame = ParticleShapes.frame(axis, true)
            var d = 1.0
            while (d <= range + 1.0E-9) {
                val r = d * sin(half)
                val y = d * cos(half)
                val points = minOf(24L, maxOf(4L, Math.round(r * 6))).toInt()
                for (i in 0 until points) {
                    val a = Math.PI * 2 * i / points
                    brush.draw(ParticleShapes.place(apex, frame, cos(a) * r, y, sin(a) * r).toLocation(w), 0.0, 1, 0.0)
                }
                d += maxOf(1.0, range / 8)
            }
        }
        val hits = ArrayList<LivingEntity>()
        for (e in w.getNearbyEntities(c.point, range, range, range)) {
            if (e !is LivingEntity) continue
            val mid = SpellRun.middle(e)
            if (!Geometry.inCone(apex, axis, range, angle, mid) || !SpellRun.sees(w, apex, mid)) continue
            cast.touchNpc(e)
            if (HitRules.shapeHits(e === caster, SpellRun.isNpc(e), false)) hits.add(e)
        }
        hits.sortBy { SpellRun.middle(it).distanceSquared(apex) }
        for (e in hits) cast.hitEntity(n, e, c)
        cast.run(n.children("on_end"), cast.eventAt(c, apex.clone().add(axis.clone().multiply(range)).toLocation(w), null))
    }

    /**
     * Chain (more-nodes §4.3): from the target (or the entity nearest the point) to the
     * nearest unused entity within jump range it can see, `jumps` times; the links are
     * picked at once and hit one after another, `delay` apart.
     */
    fun chain(n: SpellNode, c: Ctx) {
        if (!cast.startShape(false)) return
        val w = c.point.world ?: return
        val jumps = n.integer("jumps")
        val jumpRange = n.num("jump_range")
        val affects = n.str("affects")
        val reach = minOf(64.0, jumpRange * (jumps + 1))
        val found = w.getNearbyEntities(c.point, reach, reach, reach)
            .filterIsInstance<LivingEntity>()
            .filter { cast.mayLockOn(it) && HitRules.affects(affects, it is Player) }
        val mids = found.map { SpellRun.middle(it) }
        val used = HashSet<Int>()
        val links = ArrayList<LivingEntity>()
        val start = c.point.toVector()
        var next = if (c.target == null) -1 else found.indexOf(c.target)
        if (next < 0) next = Geometry.chainNext(start, mids, jumpRange, used) { i -> SpellRun.sees(w, start, mids[i]) }
        while (next >= 0) {
            used.add(next)
            links.add(found[next])
            if (links.size > jumps) break
            val here = mids[next]
            next = Geometry.chainNext(here, mids, jumpRange, used) { i -> SpellRun.sees(w, here, mids[i]) }
        }
        chainLink(n, c, w, links, 0, start, Math.round(n.num("delay") * 20), cast.trailBrush(n))
    }

    /** Link [i] of a chain, coming from [from]; after the last, on_end there. */
    private fun chainLink(n: SpellNode, c: Ctx, w: World, links: List<LivingEntity>, i: Int, from: Vector, delay: Long, brush: SpellFx.Brush?) {
        if (!caster.isOnline) return
        if (i >= links.size) {
            cast.run(n.children("on_end"), cast.eventAt(c, from.toLocation(w), null))
            return
        }
        val e = links[i]
        val there = e.isValid && e.world === w
        val to = if (there) SpellRun.middle(e) else from
        if (there) {
            if (brush != null) {
                val d = to.clone().subtract(from)
                val parts = minOf(60.0, ceil(d.length() / 0.3)).toInt()
                for (k in 1..parts) brush.draw(from.clone().add(d.clone().multiply(k.toDouble() / parts)).toLocation(w), 0.0, 1, 0.0)
            }
            cast.hitEntity(n, e, c)
        }
        val rest = Runnable { chainLink(n, c, w, links, i + 1, to, delay, brush) }
        if (delay <= 0) rest.run() else Bukkit.getScheduler().runTaskLater(cast.plugin, rest, delay)
    }
}
