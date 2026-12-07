package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.cast.SpellRun.Ctx
import me.hektortm.wossystems.systems.magic.model.SpellNode
import me.hektortm.wossystems.systems.quests.model.QuestDef
import org.bukkit.Bukkit
import org.bukkit.FluidCollisionMode
import org.bukkit.attribute.Attribute
import org.bukkit.entity.Entity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.scheduler.BukkitRunnable
import org.bukkit.util.Vector
import java.util.Locale
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.abs

/** The flow nodes of a cast: Wait, Wait for click, Repeat, Chance, Random, Check and Move. */
internal class SpellFlow(private val cast: SpellRun) {

    private val caster = cast.caster

    /** Runs the wait's nodes later at the same point with the same target; where the caster and target are is read again then. */
    fun wait(n: SpellNode, c: Ctx) {
        val ticks = maxOf(1L, Math.round(n.num("seconds") * 20))
        val later = c.age + ticks / 20.0
        Bukkit.getScheduler().runTaskLater(cast.plugin, Runnable {
            if (caster.isOnline) cast.run(n.children("then"), Ctx.of(c.point, c.dir, c.target, caster, later).withBolt(c.bolt))
        }, ticks)
    }

    /**
     * Wait for click (more-nodes spec §4.2): each wand click within `seconds` runs
     * on_click where the caster aims; with clicks left when the time ends, on_timeout runs here.
     */
    fun awaitClick(n: SpellNode, c: Ctx) {
        val range = n.num("range")
        var left = maxOf(1, n.integer("clicks"))
        var over = false
        cast.services.clicks.add(caster.uniqueId, object : ClickRouter.Listener {
            override fun live(): Boolean = !over && caster.isOnline

            override fun click(): Boolean {
                val h = Aim.of(caster, range)
                if (--left <= 0) over = true
                cast.run(n.children("on_click"), Ctx.of(h.point, caster.eyeLocation.direction, h.entity, caster, c.age))
                return over
            }
        })
        val ticks = maxOf(1L, Math.round(n.num("seconds") * 20))
        Bukkit.getScheduler().runTaskLater(cast.plugin, Runnable {
            if (over) return@Runnable
            over = true
            if (caster.isOnline) {
                cast.run(n.children("on_timeout"), Ctx.of(c.point, c.dir, c.target, caster, c.age + ticks / 20.0).withBolt(c.bolt))
            }
        }, ticks)
    }

    /** Repeat: runs its nodes now, then every `every` seconds until it ran `times` times. */
    fun repeat(n: SpellNode, c: Ctx) {
        val then = n.children("then")
        val times = n.integer("times")
        val every = maxOf(1L, Math.round(n.num("every") * 20))
        cast.run(then, c)
        if (times <= 1) return
        object : BukkitRunnable() {
            var done = 1

            override fun run() {
                if (!caster.isOnline) {
                    cancel()
                    return
                }
                cast.run(then, Ctx.of(c.point, c.dir, c.target, caster, c.age + done * every / 20.0).withBolt(c.bolt))
                if (++done >= times) cancel()
            }
        }.runTaskTimer(cast.plugin, every, every)
    }

    fun chance(n: SpellNode, c: Ctx) {
        cast.run(n.children(if (ThreadLocalRandom.current().nextDouble() * 100 < n.num("percent")) "then" else "else"), c)
    }

    /** Random: `pick` of its nodes, each at most once. */
    fun random(n: SpellNode, c: Ctx) {
        val then = n.children("then")
        for (i in Placement.pick(n.integer("pick"), then.size, ThreadLocalRandom.current())) cast.run(listOf(then[i]), c)
    }

    fun check(n: SpellNode, c: Ctx) {
        cast.run(n.children(if (passes(n, c)) "pass" else "fail"), c)
    }

    /** Check: the node's test; a test that needs a target fails without one. */
    private fun passes(n: SpellNode, c: Ctx): Boolean {
        val t = c.target?.takeIf { it.isValid }
        return when (n.str("test")) {
            "target_player" -> t is Player
            "target_mob" -> t != null && t !is Player
            "target_type" -> t != null && n.str("entities").split(",").map { it.trim().lowercase(Locale.ROOT) }
                .any { it == t.type.key.toString() || it == t.type.key.key }
            "target_health" -> t != null && Placement.compare(n.str("compare"), healthPct(t), n.num("percent"))
            "caster_health" -> Placement.compare(n.str("compare"), healthPct(caster), n.num("percent"))
            "caster_mana" -> Placement.compare(n.str("compare"), cast.services.magic(caster)?.mana() ?: 0.0, n.num("mana"))
            "caster_sneaking" -> caster.isSneaking
            "caster_on_ground" -> onGround(caster)
            "target_burning" -> t != null && t.fireTicks > 0
            "conditions" -> conditions(n)
            else -> false
        }
    }

    private fun conditions(n: SpellNode): Boolean {
        val conds = QuestDef.conditions(n.array("conditions"))
        val handler = cast.plugin.conditionHandler
        return when {
            conds.isEmpty() -> true
            "one" == n.str("condition_match") -> conds.any { handler.evaluate(caster, it, null) }
            else -> handler.checkConditions(caster, conds, null)
        }
    }

    /** Move: a new place, facing and target for its nodes. */
    fun move(n: SpellNode, c: Ctx) {
        val w = c.point.world ?: return
        val range = n.num("range")
        val aim by lazy(LazyThreadSafetyMode.NONE) { Aim.of(caster, range) }
        val old = c.target?.takeIf { it.isValid }
        val point = when (n.str("to")) {
            "caster" -> SpellRun.part(caster, "feet").toVector()
            "caster_body" -> SpellRun.part(caster, "body").toVector()
            "caster_eye" -> SpellRun.part(caster, "head").toVector()
            "target_feet" -> if (old == null) c.point.toVector() else SpellRun.part(old, "feet").toVector()
            "target" -> if (old == null) c.point.toVector() else SpellRun.part(old, "body").toVector()
            "target_head" -> if (old == null) c.point.toVector() else SpellRun.part(old, "head").toVector()
            "aim" -> aim.point.toVector()
            "ground" -> w.rayTraceBlocks(c.point, Vector(0, -1, 0), 16.0, FluidCollisionMode.NEVER, true)?.hitPosition ?: c.point.toVector()
            else -> c.point.toVector()
        }
        val facing = Placement.facing(
            n.str("facing"), c.dir, caster.eyeLocation.direction, point, caster.eyeLocation.toVector(), old?.let { SpellRun.middle(it) },
            ThreadLocalRandom.current(),
        )
        val flat = abs(facing.x) > 1.0E-6 || abs(facing.z) > 1.0E-6
        val moved = Placement.offset(point, if (flat) facing else c.dir, n.num("forward"), n.num("up"), n.num("right"))
        val target = when (n.str("target")) {
            "caster" -> caster
            "aimed" -> aim.entity
            "none" -> null
            else -> old
        }
        cast.run(n.children("then"), Ctx.of(moved.toLocation(w), facing, target, caster, c.age).withBolt(c.bolt))
    }

    private companion object {
        fun healthPct(e: LivingEntity): Double {
            val cap = e.getAttribute(Attribute.MAX_HEALTH)?.value ?: 20.0
            return if (cap <= 0) 0.0 else e.health / cap * 100
        }

        /** Called through Entity: Player's override is deprecated (it is what the client reports), the value is the same. */
        fun onGround(e: Entity): Boolean = e.isOnGround
    }
}
