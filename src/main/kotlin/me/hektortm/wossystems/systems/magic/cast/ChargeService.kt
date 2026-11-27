package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import me.hektortm.wossystems.systems.magic.model.SpellDef
import org.bukkit.NamespacedKey
import org.bukkit.Sound
import org.bukkit.attribute.Attribute
import org.bukkit.attribute.AttributeModifier
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerTeleportEvent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Spells charging (magic spec §3.2): ticks every charge, draws its particles at the wand
 * tip and the charge bar in the action bar, and fires it when it ends ([Charge]).
 * Cancels, at no cost and with a short fizzle: switching slot, the wand leaving the hand,
 * a world change or walking into a no-spell region (checked each tick), teleporting, death,
 * opening the ring ([cancel]), and damage when the spell says so. Logging out
 * cancels silently. Slowing while charging is a transient speed modifier, never saved.
 */
class ChargeService internal constructor(
    private val plugin: WoSSystems,
    private val magic: MagicSystem,
    private val cast: CastService,
) : Listener {

    private class Active(val charge: Charge, val spell: SpellDef) {
        var ticks = 0
    }

    private val active: MutableMap<UUID, Active> = ConcurrentHashMap()

    fun start() {
        plugin.server.scheduler.runTaskTimer(plugin, Runnable { tick() }, 1L, 1L)
    }

    fun isCharging(p: Player): Boolean = active.containsKey(p.uniqueId)

    /** Starts charging a tier of a spell (its checks at the click passed). */
    fun begin(p: Player, spell: SpellDef, mode: CastService.Mode) {
        val now = System.currentTimeMillis()
        val end = now + Math.round(spell.chargeTime() * 1000)
        val c = Charge(spell.id, mode, spell.level, now, end, p.inventory.heldItemSlot, p.world.name)
        active[p.uniqueId] = Active(c, spell)
        slow(p, spell.chargeSlow())
        SpellFx.sound(p.location, spell.chargeSound(), 1f, 1f)
        bar(p, spell, 0.0)
    }

    /** Cancels the player's charge, if any; `fizzle`: with the short sound and text. */
    fun cancel(p: Player, fizzle: Boolean) {
        val a = active.remove(p.uniqueId) ?: return
        slow(p, 0)
        if (fizzle && p.isOnline) {
            p.playSound(p.location, Sound.BLOCK_FIRE_EXTINGUISH, 0.5f, 1.8f)
            MagicText.actionBar(p, "cast.fizzle", "%spell%", a.spell.name())
        }
    }

    private fun tick() {
        val now = System.currentTimeMillis()
        val it = active.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            val p = plugin.server.getPlayer(e.key)
            val a = e.value
            if (p == null) {
                it.remove()
                continue
            }
            val view = Charge.View(p.isOnline, magic.wands().holdsWand(p), p.inventory.heldItemSlot,
                p.world.name, MagicFlags.castAllowed(p))
            when (a.charge.tick(now, view)) {
                Charge.Step.WAIT -> draw(p, a, now)
                Charge.Step.FIRE -> {
                    it.remove()
                    slow(p, 0)
                    val r = cast.fire(p, a.spell, a.charge.mode)
                    cast.explain(p, a.spell, r)
                }
                Charge.Step.OFFLINE -> {
                    it.remove()
                    slow(p, 0)
                }
                else -> cancel(p, true)
            }
        }
    }

    private fun draw(p: Player, a: Active, now: Long) {
        a.ticks++
        val d = a.spell
        if (d.chargeSoundLoop() && a.ticks % 20 == 0) SpellFx.sound(p.location, d.chargeSound(), 1f, 1f)
        if (a.ticks % 2 != 0) return
        if (d.chargeParticle().isNotBlank()) {
            val data = magic.players().data(p)
            val color = if ("wand" == d.chargeColor() || d.chargeColor().isBlank()) {
                if (data == null) "#FFFFFF" else CastService.wandColor(data)
            } else {
                d.chargeColor()
            }
            val eye = p.eyeLocation
            SpellFx.particle(eye.clone().add(eye.direction.normalize().multiply(0.6)), d.chargeParticle(), color, 2, 0.06)
        }
        bar(p, d, a.charge.done(now))
    }

    // ── cancels by event ──

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onDamage(e: EntityDamageEvent) {
        val p = e.entity as? Player ?: return
        val a = active[p.uniqueId]
        if (a != null && a.spell.chargeInterrupt() && e.finalDamage > 0) cancel(p, true)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onTeleport(e: PlayerTeleportEvent) {
        cancel(e.player, true)
        cast.clicks().clear(e.player.uniqueId)
    }

    @EventHandler
    fun onDeath(e: PlayerDeathEvent) {
        cancel(e.entity, false)
        cast.clicks().clear(e.entity.uniqueId)
    }

    @EventHandler
    fun onQuit(e: PlayerQuitEvent) {
        cancel(e.player, false)
        cast.clicks().clear(e.player.uniqueId)
    }

    @EventHandler
    fun onWorldChange(e: PlayerChangedWorldEvent) {
        cancel(e.player, true)
        cast.clicks().clear(e.player.uniqueId)
    }

    private companion object {
        val SLOW = NamespacedKey("wos", "spell_charge")
        const val BAR_CELLS = 12

        fun bar(p: Player, d: SpellDef, done: Double) {
            MagicText.actionBar(p, "bar.charge", "%spell%", d.name(), "%bar%", Charge.bar(done, BAR_CELLS))
        }

        /** Slows the player by `level` (0: back to normal). */
        fun slow(p: Player, level: Int) {
            val speed = p.getAttribute(Attribute.MOVEMENT_SPEED) ?: return
            speed.removeModifier(SLOW)
            if (level > 0) speed.addTransientModifier(AttributeModifier(SLOW, -0.15 * level, AttributeModifier.Operation.ADD_SCALAR))
        }
    }
}
