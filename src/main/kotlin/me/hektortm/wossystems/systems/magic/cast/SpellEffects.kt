package me.hektortm.wossystems.systems.magic.cast

import io.papermc.paper.entity.LookAnchor
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.systems.interactions.DisplaySettings.Vec3
import me.hektortm.wossystems.systems.magic.MagicRules
import me.hektortm.wossystems.systems.magic.cast.SpellRun.Ctx
import me.hektortm.wossystems.systems.magic.model.SpellNode
import org.bukkit.Location
import org.bukkit.Registry
import org.bukkit.World
import org.bukkit.attribute.Attribute
import org.bukkit.damage.DamageSource
import org.bukkit.damage.DamageType
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Mob
import org.bukkit.entity.Player
import org.bukkit.potion.PotionEffect
import org.bukkit.scheduler.BukkitRunnable
import org.bukkit.util.Vector
import java.util.IdentityHashMap
import java.util.Locale
import java.util.concurrent.ThreadLocalRandom
import java.util.function.Supplier

/** The effect nodes of a cast: they act on the event's target (or the caster) or at its point. */
internal class SpellEffects(private val cast: SpellRun) {

    private val caster = cast.caster
    private val services = cast.services

    /** Each particle shape node read once (its formulas compiled). */
    private val shapeParams = IdentityHashMap<SpellNode, ParticleShapes.Params>()

    /** Particle shapes of this cast animating now (at most `max_animations`). */
    private var animations = 0

    fun effect(n: SpellNode, event: Ctx) {
        val c = placed(n, event)
        val t = if (n.isEntityEffect) target(n, c)?.takeIf { allowed(n, it) } ?: return else null
        if (t != null) creditHit(t)
        // The target of a node that acts on one; read only by those nodes.
        val e by lazy(LazyThreadSafetyMode.NONE) { t ?: error("node ${n.type} acts on an entity, but the catalogue doesn't mark it so") }
        when (n.type) {
            "damage" -> damage(n, e)
            "heal" -> heal(e, n.num("amount"))
            "push" -> push(n, c, e)
            "turn" -> turn(n, c, e)
            "potion" -> {
                val type = SpellFx.key(n.str("effect"))?.let { Registry.EFFECT.get(it) }
                if (type != null) e.addPotionEffect(PotionEffect(type, Math.round(n.num("seconds") * 20).toInt(), maxOf(0, n.integer("level") - 1)))
            }
            "fire" -> e.fireTicks = maxOf(e.fireTicks, Math.round(n.num("seconds") * 20).toInt())
            "teleport" -> teleport(n, c)
            "particles" -> SpellFx.brush(look(n))?.draw(c.point, 0.0, n.integer("count"), n.num("spread"))
            "particle_shape" -> particleShape(n, c)
            "sound" -> SpellFx.sound(c.point, n.str("sound"), n.num("volume").toFloat(), n.num("pitch").toFloat())
            "song" -> {
                val notes = Song.schedule(n.array("notes"), n.integer("loops"))
                services.visuals.song(c.point, notes, follow(n, c), caster, "caster" == n.str("heard_by"))
            }
            "run_actions" -> runActions(n, c)
            "drop_items" -> {
                val amount = cast.budget.itemsTaken(n.integer("amount"))
                if (amount == 0) {
                    cast.overBudget("items")
                } else {
                    services.litter.dropItems(
                        c.point, n.str("item"), amount, n.num("spread"), n.num("lift"), n.integer("seconds"),
                        "vanish" == n.str("pickup"), n.str("vanish_particle"), n.str("vanish_sound"), n.bool("glow"),
                    )
                }
            }
            "falling_blocks" -> {
                val block = SpellFx.blockData(n.str("block")) ?: return
                val amount = cast.budget.itemsTaken(n.integer("amount"))
                if (amount == 0) {
                    cast.overBudget("items")
                } else {
                    services.litter.fallingBlocks(
                        c.point, block, amount, n.num("spread"), n.num("lift"), "shatter" == n.str("on_land"), n.integer("seconds"),
                    )
                }
            }
            "freeze" -> services.states.freeze(e, n.num("seconds"))
            "shield" -> services.states.shield(e, n.num("amount"), n.num("seconds"))
            "cleanse", "dispel" -> cleanse(n, e)
            "mana" -> mana(n, e)
            "firework" -> {
                val fade = n.str("color2")
                services.visuals.firework(
                    c.point, cast.color(n.str("color")), if (fade.isBlank()) "" else cast.color(fade), n.str("style"),
                    n.bool("flicker"), n.bool("trail"), n.num("height"), n.integer("flight"),
                )
            }
            "lightning" -> services.visuals.lightning(c.point)
            "vanish" -> services.states.vanish(caster, n.num("seconds"), n.bool("ends_on_cast"), n.bool("ends_on_damage"))
            "fly" -> (t as? Player)?.let { services.states.fly(it, n.num("seconds"), n.num("speed")) }
            "glide" -> (t as? Player)?.let { services.states.glide(it, n.num("seconds"), n.num("lift"), n.num("boost"), n.bool("ends_on_land")) }
            "display" -> display(n, c)
            "wear" -> services.litter.modelled(n.str("item"), n.str("model"))?.let {
                services.visuals.wear(e, n.str("slot"), it, n.num("seconds"), n.bool("self_view"))
            }
            "attribute" -> services.states.attribute(
                e, cast.reported.id, n.str("attribute"), n.str("mode"), n.num("amount"), n.num("seconds"), (t as? Player)?.let { services.magic(it) },
            )
            "fake_blocks" -> {
                val block = SpellFx.blockData(n.str("block")) ?: return
                val cells = Geometry.fakeCells(n.str("form"), Math.round(n.num("radius")).toInt(), c.dir)
                val allowed = cast.budget.fakeBlocks(cells.size)
                if (allowed < cells.size) cast.overBudget("fake blocks")
                if (allowed > 0) services.visuals.fakeBlocks(c.point, block, cells.subList(0, allowed), n.num("seconds"))
            }
            "aggro" -> (t as? Mob)?.target = if ("calm" == n.str("mode")) null else caster
        }
    }

    private fun target(n: SpellNode, c: Ctx): LivingEntity? {
        val affects = n.str("affects")
        if ("caster" == affects) return caster
        val t = c.target ?: return null
        return if (t.isValid && HitRules.affects(affects, t is Player)) t else null
    }

    private fun allowed(n: SpellNode, t: LivingEntity): Boolean {
        val isCaster = t === caster
        val pvpAllows = t is Player && !isCaster && (ignoresPvp(n) || cast.pvp.mayHurt(caster, t))
        return HitRules.mayAffect(n.kind.harmful(n), isCaster, t is Player, pvpAllows)
    }

    /** Hit XP for an entity an effect acts on: once per cast, never the caster unless the spell only acts on the caster. */
    private fun creditHit(t: LivingEntity) {
        if (HitRules.givesXp(t === caster, cast.spell.casterOnly) && cast.hitXp.add(t.uniqueId)) cast.xp.hit()
    }

    /**
     * Place at (2026-11-03 spec §1): an effect with `at` set to a part of the target or
     * the caster happens there instead of at the event's point; the facing and the target stay.
     * A target part without a (valid) target keeps the point.
     */
    private fun placed(n: SpellNode, c: Ctx): Ctx {
        val at = n.str("at")
        val who = when {
            at.startsWith("caster_") -> caster
            at.startsWith("target_") -> c.target?.takeIf { it.isValid }
            else -> null
        } ?: return c
        return c.copy(point = SpellRun.part(who, Placement.bodyPart(at)))
    }

    private fun damage(n: SpellNode, t: LivingEntity) {
        cast.deaths.remember(t, caster, cast.reported.name())
        val before = t.health + t.absorptionAmount
        t.damage(MagicRules.damage(n.num("amount"), cast.damagePct), damageSource(n, t))
        val after = if (t.isDead) 0.0 else t.health + t.absorptionAmount
        if (t.isDead && HitRules.givesXp(t === caster, cast.spell.casterOnly) && cast.killXp.add(t.uniqueId)) cast.xp.kill()
        val steal = EffectRules.lifesteal(n.num("lifesteal"), before, after)
        if (steal > 0 && !caster.isDead) heal(caster, steal)
    }

    /**
     * Spell damage comes from the caster, so Paper credits the kill. With Ignore PvP on another
     * player that hit would be cancelled again by the PvP plugin and WorldGuard, so it has no
     * source entity, and the caster is made the killer by hand.
     */
    private fun damageSource(n: SpellNode, t: LivingEntity): DamageSource {
        if (ignoresPvp(n) && t is Player && t !== caster) {
            t.killer = caster
            return DamageSource.builder(DamageType.MAGIC).build()
        }
        return DamageSource.builder(DamageType.MAGIC).withCausingEntity(caster).withDirectEntity(caster).build()
    }

    private fun cleanse(n: SpellNode, t: LivingEntity) {
        val named = SpellFx.key(n.str("effect"))?.let { Registry.EFFECT.get(it) }
        for (pe in t.activePotionEffects.toList()) {
            if (EffectRules.removes(n.str("remove"), pe.type.category, pe.type == named)) t.removePotionEffect(pe.type)
        }
        if ("cleanse" == n.type && n.bool("extinguish")) t.fireTicks = 0
    }

    /** Mana (more-nodes §4.5): players with magic only; drain gives the caster what it took. */
    private fun mana(n: SpellNode, t: LivingEntity) {
        if (t !is Player) return
        val d = services.magic(t) ?: return
        val amount = n.num("amount")
        if ("give" == n.str("mode")) {
            d.mana += amount
            return
        }
        val taken = EffectRules.manaTaken(d.mana, amount)
        d.mana -= taken
        val mine = if ("drain" == n.str("mode")) services.magic(caster) else null
        if (mine != null) mine.mana += taken
    }

    /**
     * Push / pull (spec §3.3): through the target's motion, capped at max_velocity. A mob's
     * knockback resistance counts; anything riding is not moved.
     */
    private fun push(n: SpellNode, c: Ctx, t: LivingEntity) {
        if (t.isInsideVehicle) return
        val fixed = Vector(n.num("x"), n.num("y"), n.num("z"))
        val v = Movement.push(
            n.str("direction"), caster.location.toVector(), t.location.toVector(), c.point.toVector(),
            caster.eyeLocation.direction, t.eyeLocation.direction, fixed, n.num("strength"), n.num("lift"),
        )
        if (t !is Player) {
            val resist = t.getAttribute(Attribute.KNOCKBACK_RESISTANCE)
            val keep = if (resist == null) 1.0 else maxOf(0.0, 1 - resist.value)
            v.setX(v.x * keep).setZ(v.z * keep)
        }
        val next = if (n.bool("replace")) v else t.velocity.add(v)
        t.velocity = Movement.cap(next, cast.spell.catalog.limits.maxVelocity.toDouble())
        val noFall = n.num("no_fall")
        if (noFall > 0) cast.falls.protect(t, noFall)
    }

    /** Turn (spec §3.3): where the target looks, kept in place with its motion. */
    private fun turn(n: SpellNode, c: Ctx, t: LivingEntity) {
        val eye = t.eyeLocation
        val at = Movement.lookPoint(
            n.str("to"), eye.toVector(), eye.direction, c.point.toVector(), caster.eyeLocation.toVector(), n.num("yaw"), n.num("pitch"),
        )
        t.lookAt(at.x, at.y, at.z, LookAnchor.EYES)
    }

    private fun teleport(n: SpellNode, c: Ctx) {
        val who = (if ("target" == n.str("who")) c.target else caster) ?: return
        if (!allowed(n, who)) return
        if (who !== caster) creditHit(who)
        // Where the caster / target were when the event happened, not where they are now:
        // an earlier teleport of this event must not move the destination (a swap).
        val to = when (n.str("to")) {
            "caster" -> c.casterAt.clone()
            "target" -> c.targetAt?.clone() ?: return
            else -> c.point.clone()
        }
        to.yaw = who.location.yaw
        to.pitch = who.location.pitch
        who.teleport(to)
    }

    /** Display (more-nodes §4.4): at the point, or kept on the target / caster while it lasts. */
    private fun display(n: SpellNode, c: Ctx) {
        if (!cast.budget.display()) {
            cast.overBudget("displays")
            return
        }
        val follow = follow(n, c)
        val at = follow?.get() ?: c.point
        val target = c.target?.name ?: ""
        val text = SpellDisplays.TextStyle(
            n.integer("line_width"), SpellDisplays.background(optionalColor(n.str("background")), n.integer("background_opacity")),
            n.integer("text_opacity"),
            SpellDisplays.textFlags(n.bool("text_shadow"), n.bool("see_through"), n.bool("default_background"), n.str("text_align")),
        )
        val axis = n.str("spin_axis")
        // Filled in once when the display appears (the caster's values; cheap, loaded data only).
        val shown = cast.plugin.placeholderResolver
            .resolvePlaceholders(n.str("text").replace("{caster}", caster.name).replace("{target}", target), caster).orEmpty()
        val look = SpellDisplays.DisplayLook(
            n.str("kind"), n.str("item"), n.str("model"), n.str("item_transform"), n.str("block"), shown, text,
            n.num("scale"), Vec3(n.num("scale_x"), n.num("scale_y"), n.num("scale_z")), Vec3(n.num("rotate_x"), n.num("rotate_y"), n.num("rotate_z")),
            Vec3(n.num("offset_x"), n.num("offset_y"), n.num("offset_z")), n.num("up"), n.num("spin"), axis.firstOrNull() ?: 'y',
            n.str("billboard"), n.str("grow"), n.bool("glow"), optionalColor(n.str("glow_color")),
            SpellDisplays.brightness(n.str("brightness"), n.integer("block_light"), n.integer("sky_light")),
            n.num("view_range").toFloat(), n.num("shadow_radius").toFloat(), n.num("shadow_strength").toFloat(), n.num("seconds"),
            head = n.str("head"),
        )
        services.visuals.displays.show(at, look, follow)
    }

    /**
     * Where a following display or song is each step: the part chosen in Place at (body when it is
     * point) of the target or the caster; null when it doesn't follow, or the entity is gone.
     */
    private fun follow(n: SpellNode, c: Ctx): Supplier<Location?>? {
        val followed = when (n.str("follow")) {
            "target" -> c.target?.takeIf { it.isValid }
            "caster" -> caster
            else -> null
        } ?: return null
        val anchor = Placement.bodyPart(n.str("at"))
        return Supplier { if (followed.isValid) SpellRun.part(followed, anchor) else null }
    }

    /** An optional colour field: "" stays none, "wand" or #RRGGBB becomes #RRGGBB. */
    private fun optionalColor(value: String): String = if (value.isBlank()) "" else cast.color(value)

    /** The look of a particles / particle_shape node; "wand" colours become the caster's. */
    private fun look(n: SpellNode): SpellFx.Look {
        val second = n.str("color2")
        return SpellFx.Look(
            n.str("particle"), cast.color(n.str("color")), if (second.isBlank()) "" else cast.color(second),
            n.num("size").toFloat(), n.str("material"), n.num("speed"),
        )
    }

    /**
     * A particle shape at the event's point: drawn once, or (with a duration) redrawn every
     * interval while it animates. At most `max_animations` of a cast run at once.
     */
    private fun particleShape(n: SpellNode, c: Ctx) {
        val brush = SpellFx.brush(look(n)) ?: return
        val w = c.point.world ?: return
        val shape = shapeParams.getOrPut(n) { ParticleShapes.Params.of(n) }
        val frame = ParticleShapes.frame(c.dir, "look" == n.str("facing"))
        val origin = c.point.toVector().add(ParticleShapes.horizontal(c.dir).multiply(n.num("forward"))).add(Vector(0.0, n.num("up"), 0.0))
        val jitter = n.num("jitter")
        val duration = n.num("duration")
        if (duration <= 0) {
            drawShape(shape, brush, w, origin, frame, jitter, c.age, 1.0)
            return
        }
        if (animations >= cast.spell.catalog.limits.maxAnimations) return
        animations++
        val every = maxOf(1, Math.round(n.num("interval") * 20).toInt())
        object : BukkitRunnable() {
            var ticks = 0

            override fun run() {
                val elapsed = ticks / 20.0
                if (!caster.isOnline || elapsed > duration) {
                    cancel()
                    animations--
                    return
                }
                drawShape(shape, brush, w, origin, frame, jitter, c.age + elapsed, minOf(1.0, elapsed / duration))
                ticks += every
            }
        }.runTaskTimer(cast.plugin, 0L, every.toLong())
    }

    /**
     * The node's command lines, run for the caster or (Run for: target) for the target player:
     * then `@p`, `send_message`, `sudo`, `server connect` … act on the target. For the target
     * it needs a player target and obeys PvP like teleport.
     */
    private fun runActions(n: SpellNode, c: Ctx) {
        var forWhom = caster
        if ("target" == n.str("who")) {
            val t = c.target as? Player ?: return
            if (!t.isValid || !allowed(n, t)) return
            if (t !== caster) creditHit(t)
            forWhom = t
        }
        val p = c.point
        val target = c.target?.name ?: ""
        val lines = n.strings("commands").map { line ->
            line.replace("{caster}", caster.name).replace("{target}", target)
                .replace("{x}", fmt(p.x)).replace("{y}", fmt(p.y)).replace("{z}", fmt(p.z))
                .replace("{world}", p.world?.name ?: "")
        }
        cast.plugin.actionHandler.executeActions(forWhom, lines, ActionHandler.SourceType.SPELL, cast.spell.id, null)
    }

    private companion object {
        /** Ignore PvP on a harmful node: it acts on players with PvP off and in PvP-denied regions too. */
        fun ignoresPvp(n: SpellNode): Boolean = n.bool("ignore_pvp")

        fun heal(t: LivingEntity, amount: Double) {
            val cap = t.getAttribute(Attribute.MAX_HEALTH)?.value ?: 20.0
            t.health = minOf(cap, t.health + amount)
        }

        fun drawShape(
            shape: ParticleShapes.Params, brush: SpellFx.Brush, w: World, origin: Vector, frame: Array<Vector>, jitter: Double, t: Double, life: Double,
        ) {
            val rnd = ThreadLocalRandom.current()
            for (q in ParticleShapes.draw(shape, t, life)) {
                val at = ParticleShapes.place(origin, frame, q[0], q[1], q[2])
                if (jitter > 0) at.add(Vector(rnd.nextDouble(-jitter, jitter), rnd.nextDouble(-jitter, jitter), rnd.nextDouble(-jitter, jitter)))
                brush.draw(at.toLocation(w), q[3], 1, 0.0)
            }
        }

        fun fmt(v: Double): String = String.format(Locale.ROOT, "%.2f", v)
    }
}
