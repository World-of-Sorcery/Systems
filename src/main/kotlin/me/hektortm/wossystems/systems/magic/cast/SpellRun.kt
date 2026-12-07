package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wosCore.pvp.PvpCheck
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.systems.magic.MagicData
import me.hektortm.wossystems.systems.magic.model.SpellDef
import me.hektortm.wossystems.systems.magic.model.SpellNode
import org.bukkit.Bukkit
import org.bukkit.FluidCollisionMode
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.entity.Entity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.util.Vector
import java.util.UUID
import java.util.function.Predicate
import java.util.logging.Level

/**
 * One cast of a spell: runs its node tree (magic spec §3.3). A shape starts where its
 * event happened and runs its outlets' nodes where its own events happen; effects act on
 * the context's target (or the caster) or at its point. Everything stops when the caster
 * leaves. One failing node is logged once and skipped; the rest of the spell runs.
 *
 * This class holds what the whole cast shares (budget, counters, XP, the spell locks that
 * reacted) and picks the part that runs each node: [SpellBolts] (projectile, fragments,
 * change bolt), [SpellAreas] (area, orbit), [SpellSweeps] (beam, cone, chain), [SpellFlow]
 * (wait, repeat, check …) and [SpellEffects] (everything else).
 */
internal class SpellRun private constructor(
    val plugin: WoSSystems,
    val caster: Player,
    val spell: SpellDef,
    /** The spell the player cast: hit events and death messages name it, also inside Cast spell. */
    val reported: SpellDef,
    private val wandColor: String,
    val damagePct: Double,
    val pvp: PvpCheck,
    val deaths: SpellDeaths,
    val xp: XpSink,
    val falls: FallGuard,
    val services: Services,
    val budget: CastBudget,
    /** How many Cast spell nodes deep this run is (0: the spell the player cast). */
    private val depth: Int,
    /** Targets that gave hit / kill XP in this cast: each counts once. */
    val hitXp: MutableSet<UUID>,
    val killXp: MutableSet<UUID>,
    /** The spell locks that reacted in this cast (their keys): each reacts once. */
    private val lockHits: MutableSet<String>,
) {

    constructor(
        plugin: WoSSystems, caster: Player, spell: SpellDef, wandColor: String, damagePct: Double, pvp: PvpCheck, deaths: SpellDeaths,
        xp: XpSink, falls: FallGuard, services: Services,
    ) : this(
        plugin, caster, spell, spell, wandColor, damagePct, pvp, deaths, xp, falls, services, CastBudget(spell.catalog.limits),
        0, HashSet(), HashSet(), HashSet(),
    )

    /** A spell cast by a Cast spell node of [outer]: same caster, budget and hit events; no XP. */
    private constructor(outer: SpellRun, spell: SpellDef) : this(
        outer.plugin, outer.caster, spell, outer.reported, outer.wandColor, outer.damagePct, outer.pvp, outer.deaths, XpSink.NONE,
        outer.falls, outer.services, outer.budget, outer.depth + 1, outer.hitXp, outer.killXp, outer.lockHits,
    )

    /**
     * Where a node runs: the point (and look direction), the target entity if the event has
     * one, where the caster and the target were when the event happened (teleports go
     * there, so two of them swap the pair in either order), and the seconds since the
     * shape that made the event started (particle shapes animate by it), and the bolt the
     * event is of while it still flies (Change bolt changes it; flow nodes keep it).
     */
    data class Ctx(
        val point: Location, val dir: Vector, val target: LivingEntity?, val casterAt: Location, val targetAt: Location?,
        val age: Double, val bolt: Bolt?,
    ) {
        fun withBolt(b: Bolt?): Ctx = copy(bolt = b)

        companion object {
            fun of(point: Location, dir: Vector, target: LivingEntity?, caster: Player, age: Double): Ctx =
                Ctx(point, dir, target, caster.location, target?.location, age, null)
        }
    }

    /** Where a cast's hit and kill XP goes (spec §3.5); [NONE] for test and free casts. */
    interface XpSink {
        fun hit()

        fun kill()

        companion object {
            val NONE: XpSink = object : XpSink {
                override fun hit() {}

                override fun kill() {}
            }
        }
    }

    /**
     * What a cast needs from the rest of magic: the click router, the litter service, the
     * barriers of stops_spells, the timed effects (freeze, shield …), the looks-only effects,
     * the spell locks, the tier of a published spell for this caster's level (null: no such
     * spell) for Cast spell, and a player's magic (null: none) for mana.
     */
    class Services(
        val clicks: ClickRouter, val litter: SpellLitter, val barriers: Barriers, val states: TimedStates, val visuals: SpellVisuals,
        val locks: SpellLocks, val spells: (String) -> SpellDef?, val magic: (Player) -> MagicData?,
    )

    private var shapes = 0
    private var areaShapes = 0
    private var warned = false

    private val bolts = SpellBolts(this)
    private val areas = SpellAreas(this)
    private val sweeps = SpellSweeps(this)
    private val flow = SpellFlow(this)
    private val effects = SpellEffects(this)

    fun run(nodes: List<SpellNode>, c: Ctx) {
        for (n in nodes) {
            if (!caster.isOnline) return
            try {
                node(n, c)
            } catch (e: RuntimeException) {
                if (!warned) {
                    warned = true
                    plugin.logger.log(Level.WARNING, "[Magic] spell ${spell.id}: node ${n.type} failed", e)
                }
            }
        }
    }

    private fun node(n: SpellNode, c: Ctx) {
        if (!budget.run()) {
            overBudget("node runs")
            return
        }
        when (n.type) {
            "projectile" -> bolts.projectile(n, c)
            "fragments" -> bolts.fragments(n, c)
            "change_bolt" -> bolts.change(n, c)
            "area" -> areas.area(n, c)
            "orbit" -> areas.orbit(n, c)
            "beam" -> sweeps.beam(n, c)
            "cone" -> sweeps.cone(n, c)
            "chain" -> sweeps.chain(n, c)
            "self" -> run(n.children("then"), eventAt(c, caster.location.add(0.0, 1.0, 0.0), caster))
            "at_level" -> run(n.children("then"), c) // parsed only into the tiers that reach its level
            "wait" -> flow.wait(n, c)
            "await_click" -> flow.awaitClick(n, c)
            "repeat" -> flow.repeat(n, c)
            "chance" -> flow.chance(n, c)
            "random" -> flow.random(n, c)
            "check" -> flow.check(n, c)
            "move_point" -> flow.move(n, c)
            "cast_spell" -> castSpell(n, c)
            else -> effects.effect(n, c)
        }
    }

    /**
     * Cast spell: the named published spell runs here at the caster's level of it, with this
     * cast's budget, no costs and no XP. At most `max_cast_depth` deep.
     */
    private fun castSpell(n: SpellNode, c: Ctx) {
        if (depth >= spell.catalog.limits.maxCastDepth) {
            overBudget("cast_spell depth")
            return
        }
        val inner = services.spells(n.str("spell")) ?: return
        SpellRun(this, inner).run(inner.roots, c)
    }

    /** Logs once per cast that it ran out of something (more-nodes spec §3.4). */
    fun overBudget(what: String) {
        if (budget.firstOver()) {
            plugin.logger.warning("[Magic] spell ${reported.id} cast by ${caster.name}: over its $what budget, the rest is skipped")
        }
    }

    /** A new event at [p] with target [t], facing as [c] did. */
    fun eventAt(c: Ctx, p: Location, t: LivingEntity?): Ctx = Ctx.of(p, c.dir, t, caster, 0.0)

    /** A colour field: "wand" (or none) is the caster's wand colour. */
    fun color(value: String): String = if ("wand" == value || value.isBlank()) wandColor else value

    /** Counts a new shape (and area); false once the spell's `max_shapes` / `max_areas` are used. */
    fun startShape(area: Boolean): Boolean {
        val limits = spell.catalog.limits
        if (++shapes > limits.maxShapes) return false
        return !area || ++areaShapes <= limits.maxAreas
    }

    /**
     * A spell lock the shape touched reacts (spec §9, once per cast). Shapes never hit NPCs,
     * so an NPC is only touched; blocks a bolt or beam passes through are touched too.
     */
    fun touch(lock: SpellLocks.Lock?) {
        services.locks.hit(lock, caster, reported, lockHits)
    }

    /** The NPC's spell lock reacts, if it has one. */
    fun touchNpc(e: Entity) {
        if (isNpc(e)) touch(services.locks.of(e))
    }

    /** The locks inside an area: bound blocks and placed items (by their centre) and NPCs (by their feet). */
    fun touchLocksIn(center: Location, isIn: Predicate<Vector>, reach: Double) {
        for (lock in services.locks.near(center, reach)) {
            if (isIn.test(lock.where.clone().add(0.5, 0.5, 0.5).toVector())) touch(lock)
        }
        val w = center.world ?: return
        for (e in w.getNearbyEntities(center, reach, reach, reach)) {
            if (isNpc(e) && isIn.test(e.location.toVector())) touchNpc(e)
        }
    }

    /** [bolt]: the bolt that hit, when it flies on (pierce), so Change bolt can change it. */
    fun hitEntity(shape: SpellNode, e: LivingEntity, c: Ctx, bolt: Bolt? = null) {
        val mid = e.location.add(0.0, e.height / 2, 0.0)
        Bukkit.getPluginManager().callEvent(SpellHitEvent(caster, reported, e, null, mid))
        run(shape.children("on_hit_entity"), eventAt(c, mid, e).withBolt(bolt))
    }

    fun hitBlock(shape: SpellNode, b: Block, where: Location, c: Ctx) {
        Bukkit.getPluginManager().callEvent(SpellHitEvent(caster, reported, null, b, where))
        touch(services.locks.at(b))
        run(shape.children("on_hit_block"), eventAt(c, where, null))
    }

    /** Whether a bolt may lock onto (or a chain jump to) [e]: never the caster, an NPC, or a player the caster may not hurt. */
    fun mayLockOn(e: LivingEntity): Boolean {
        if (e === caster || isNpc(e) || e.isDead) return false
        return e !is Player || pvp.mayHurt(caster, e)
    }

    /** The look of a shape's trail, or null for none. */
    fun trailLook(n: SpellNode): SpellFx.Look? {
        val particle = n.str("particle")
        return if (particle.isBlank()) null else trailLook(particle, n.str("color"))
    }

    fun trailLook(particle: String, color: String): SpellFx.Look = SpellFx.Look(particle, color(color), "", 1.1f, "", 0.0)

    /** The brush of a shape's trail (its particle and colour), or null for none. */
    fun trailBrush(n: SpellNode): SpellFx.Brush? = trailLook(n)?.let { SpellFx.brush(it) }

    companion object {
        /** How far a bolt moves (and a beam looks for blocks) per step. */
        const val STEP = 0.5

        /** How far apart the particles of a winding trail are. */
        const val TRAIL_STEP = 0.25

        fun isNpc(e: Entity): Boolean = e.hasMetadata("NPC")

        fun middle(e: LivingEntity): Vector = e.location.add(0.0, e.height / 2, 0.0).toVector()

        /** Whether nothing solid is between [a] and [b]. */
        fun sees(w: World, a: Vector, b: Vector): Boolean {
            val d = b.clone().subtract(a)
            val len = d.length()
            return len < 1.0E-6 || w.rayTraceBlocks(a.toLocation(w), d, len, FluidCollisionMode.NEVER, true) == null
        }

        /**
         * A part of an entity (2026-11-03 spec §1): `feet` where it stands, `head` its
         * eyes, else its middle; facing as its body turns (the head as the head turns).
         */
        fun part(e: LivingEntity, part: String): Location {
            val at = when (part) {
                "feet" -> e.location
                "head" -> e.eyeLocation
                else -> e.location.add(0.0, e.height / 2, 0.0)
            }
            if ("head" != part) at.yaw = e.bodyYaw
            return at
        }
    }
}
