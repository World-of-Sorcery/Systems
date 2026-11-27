package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.MagicData
import org.bukkit.GameMode
import org.bukkit.NamespacedKey
import org.bukkit.Registry
import org.bukkit.attribute.Attribute
import org.bukkit.attribute.AttributeModifier
import org.bukkit.entity.Entity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityToggleGlideEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.world.EntitiesLoadEvent
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask
import org.bukkit.util.Vector
import java.util.UUID

/**
 * Effects that last a while and must end cleanly (more-nodes spec §4.5): freeze, shield,
 * vanish, fly, glide, and attribute changes (2026-11-03 spec §3). Each ends by its own timer; what could outlive a logout or restart is
 * put right when the entity is seen again.
 */
class TimedStates(private val plugin: Plugin, private val falls: FallGuard) : Listener {

    private data class Vanish(val end: BukkitTask, val endsOnCast: Boolean, val endsOnDamage: Boolean)

    private data class Glide(val end: BukkitTask, val from: Long, val endsOnLand: Boolean)

    private val vanished = HashMap<UUID, Vanish>()
    private val flying = HashMap<UUID, BukkitTask>()
    private val gliding = HashMap<UUID, Glide>()

    /** The end of each running Minecraft attribute change, by "entity uuid:modifier key". */
    private val attributeEnds = HashMap<String, BukkitTask>()

    private val scheduler get() = plugin.server.scheduler

    // ── freeze ──

    /**
     * Freeze: fully frozen like powder snow (overlay, slowness, freeze damage by the game's
     * rules), locked until the longest running freeze of the entity ends; then it thaws as usual.
     */
    fun freeze(e: LivingEntity, seconds: Double) {
        val ticks = Math.round(seconds * 20).toInt()
        if (ticks <= 0) return
        val pdc = e.persistentDataContainer
        val had = pdc.get(FROZEN, PersistentDataType.LONG)
        val end = maxOf(System.currentTimeMillis() + ticks * 50L, had ?: 0)
        pdc.set(FROZEN, PersistentDataType.LONG, end)
        e.freezeTicks = e.maxFreezeTicks
        e.lockFreezeTicks(true)
        thawLater(e, ticks.toLong())
    }

    private fun thawLater(e: Entity, ticks: Long) {
        scheduler.runTaskLater(plugin, Runnable { thaw(e) }, maxOf(1L, ticks))
    }

    // ── shield ──

    /**
     * Shield: `amount` absorption, through a transient raise of the entity's max
     * absorption (absorption above it can't be held). When it ends the raise goes and the
     * absorption is cut to the new max, so only what is left of this shield is lost.
     */
    fun shield(e: LivingEntity, amount: Double, seconds: Double) {
        val max = e.getAttribute(Attribute.MAX_ABSORPTION)
        if (max == null || amount <= 0) return
        val raise = AttributeModifier(NamespacedKey("wos", "spell_shield_" + UUID.randomUUID()), amount, AttributeModifier.Operation.ADD_NUMBER)
        max.addTransientModifier(raise)
        e.absorptionAmount = minOf(max.value, e.absorptionAmount + amount)
        scheduler.runTaskLater(plugin, Runnable {
            val now = e.getAttribute(Attribute.MAX_ABSORPTION) ?: return@Runnable
            now.removeModifier(raise)
            if (e.isValid) e.absorptionAmount = minOf(e.absorptionAmount, now.value)
        }, maxOf(1L, Math.round(seconds * 20)))
    }

    // ── attribute ──

    /**
     * Attribute: changes `attribute` of `e` by `amount` (`mode` add /
     * percent) for `seconds`. The same spell and attribute replace their earlier change
     * and its time. Minecraft attributes use a transient modifier (never saved, so a restart
     * or logout ends it); the magic ones a timed bonus on `magic` (null: no magic, nothing).
     *
     * @return whether anything changed
     */
    fun attribute(e: LivingEntity, spellId: String, attribute: String, mode: String, amount: Double, seconds: Double, magic: MagicData?): Boolean {
        val ticks = maxOf(1L, Math.round(seconds * 20))
        val key = EffectRules.attributeKey(spellId, attribute)
        val bonus = EffectRules.magicBonus(attribute, amount)
        if (bonus != null) {
            if (magic == null) return false
            magic.spellBonus(key, bonus, System.currentTimeMillis() + ticks * 50)
            return true
        }
        val type = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(attribute)) ?: return false
        val inst = e.getAttribute(type) ?: return false
        val mod = NamespacedKey("wos", key)
        inst.removeModifier(mod)
        inst.addTransientModifier(AttributeModifier(mod, EffectRules.modifierAmount(mode, amount),
            if ("percent" == mode) AttributeModifier.Operation.MULTIPLY_SCALAR_1 else AttributeModifier.Operation.ADD_NUMBER))
        val endKey = e.uniqueId.toString() + ":" + key
        attributeEnds.remove(endKey)?.cancel()
        attributeEnds[endKey] = scheduler.runTaskLater(plugin, Runnable {
            attributeEnds.remove(endKey)
            val now = e.getAttribute(type)
            now?.removeModifier(mod)
            if (type == Attribute.MAX_HEALTH && e.isValid && now != null && e.health > now.value) e.health = now.value
        }, ticks)
        return true
    }

    // ── vanish ──

    /**
     * Vanish: hidden from every other player (joiners too) for `seconds`; mobs still
     * see them. A new vanish replaces a running one. Ends on time, logout, death and (when
     * set) the caster's next cast or damage.
     */
    fun vanish(p: Player, seconds: Double, endsOnCast: Boolean, endsOnDamage: Boolean) {
        vanished.remove(p.uniqueId)?.end?.cancel()
        for (other in plugin.server.onlinePlayers) {
            if (other !== p) other.hidePlayer(plugin, p)
        }
        val end = scheduler.runTaskLater(plugin, Runnable { unvanish(p) }, maxOf(1L, Math.round(seconds * 20)))
        vanished[p.uniqueId] = Vanish(end, endsOnCast, endsOnDamage)
    }

    private fun unvanish(p: Player) {
        val v = vanished.remove(p.uniqueId) ?: return
        v.end.cancel()
        for (other in plugin.server.onlinePlayers) other.showPlayer(plugin, p)
    }

    // ── fly ──

    /**
     * Fly: flight at `speed` for `seconds`. At the end the old fly speed comes
     * back; flight is taken away only when the player didn't have it (then no fall damage
     * until they land). A new fly while one runs only resets its time.
     */
    fun fly(p: Player, seconds: Double, speed: Double) {
        val pdc = p.persistentDataContainer
        if (!pdc.has(FLYING)) {
            pdc.set(FLYING, PersistentDataType.FLOAT, p.flySpeed)
            if (mayTakeFlight(p.allowFlight, p.gameMode)) pdc.set(FLIGHT_GIVEN, PersistentDataType.BYTE, 1.toByte())
        }
        flying.remove(p.uniqueId)?.cancel()
        p.allowFlight = true
        p.isFlying = true
        p.flySpeed = maxOf(0.05, minOf(0.3, speed)).toFloat()
        flying[p.uniqueId] = scheduler.runTaskLater(plugin, Runnable { land(p, true) }, maxOf(1L, Math.round(seconds * 20)))
    }

    /** Ends a spell's flight: speed back, and flight away when it was the spell's (with a fall guard when `guard`). */
    private fun land(p: Player, guard: Boolean) {
        flying.remove(p.uniqueId)?.cancel()
        val pdc = p.persistentDataContainer
        val speed = pdc.get(FLYING, PersistentDataType.FLOAT) ?: return
        val given = pdc.has(FLIGHT_GIVEN)
        pdc.remove(FLYING)
        pdc.remove(FLIGHT_GIVEN)
        p.flySpeed = speed
        if (given && mayTakeFlight(false, p.gameMode)) { // switched to creative meanwhile: keep it
            val wasFlying = p.isFlying
            p.isFlying = false
            p.allowFlight = false
            if (wasFlying && guard) falls.protect(p, 30.0)
        }
    }

    // ── glide ──

    /**
     * Glide (2026-11-03): elytra gliding for `seconds`, with or without an elytra. `lift`
     * and `boost` push the player off at the start. A new glide while one runs only resets the
     * time. The game's "stop gliding" is refused while it lasts, except by landing or water when
     * `endsOnLand`; when the time is up the game takes the glide away (no elytra) and they
     * take no fall damage until they land. Kept in memory only: gliding is not saved.
     */
    fun glide(p: Player, seconds: Double, lift: Double, boost: Double, endsOnLand: Boolean) {
        gliding.remove(p.uniqueId)?.end?.cancel()
        val push = p.location.direction.multiply(boost).add(Vector(0.0, lift, 0.0))
        if (push.lengthSquared() > 0) p.velocity = p.velocity.add(push)
        val end = scheduler.runTaskLater(plugin, Runnable { stopGlide(p, true) }, maxOf(1L, Math.round(seconds * 20)))
        gliding[p.uniqueId] = Glide(end, System.currentTimeMillis(), endsOnLand)
        p.isGliding = true
    }

    /** Ends a spell's glide; with `guard`, a player still in the air takes no fall damage until they land. */
    private fun stopGlide(p: Player, guard: Boolean) {
        val g = gliding.remove(p.uniqueId) ?: return
        g.end.cancel()
        if (guard && p.isOnline && !onGround(p)) falls.protect(p, 30.0)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onGlideToggle(e: EntityToggleGlideEvent) {
        if (e.isGliding) return
        val p = e.entity as? Player ?: return
        val g = gliding[p.uniqueId] ?: return
        if (keepsGliding(g.endsOnLand, System.currentTimeMillis() - g.from, onGround(p), p.isInWater, p.isInsideVehicle)) {
            e.isCancelled = true
        } else {
            stopGlide(p, false)
        }
    }

    // ── events ──

    @EventHandler(priority = EventPriority.MONITOR)
    fun onCast(e: SpellCastEvent) {
        val v = vanished[e.caster.uniqueId]
        if (v != null && v.endsOnCast) unvanish(e.caster)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onDamage(e: EntityDamageEvent) {
        val p = e.entity as? Player ?: return
        val v = vanished[p.uniqueId]
        if (v != null && v.endsOnDamage) unvanish(p)
    }

    @EventHandler
    fun onDeath(e: PlayerDeathEvent) {
        unvanish(e.entity)
        land(e.entity, false)
        stopGlide(e.entity, false)
    }

    @EventHandler
    fun onQuit(e: PlayerQuitEvent) {
        unvanish(e.player)
        land(e.player, false) // abilities are saved with the player: never log out with a spell's flight
        stopGlide(e.player, false)
    }

    /** An entity seen again after a logout, unload or restart: thawed now if its freeze is over, else when it is. */
    private fun seen(e: Entity) {
        val end = e.persistentDataContainer.get(FROZEN, PersistentDataType.LONG)
        if (end != null) thawLater(e, (end - System.currentTimeMillis()) / 50)
    }

    @EventHandler
    fun onJoin(e: PlayerJoinEvent) {
        val p = e.player
        seen(p)
        land(p, true) // a flight a crash left behind
        for (id in vanished.keys) {
            val hidden = plugin.server.getPlayer(id)
            if (hidden != null && hidden !== p) p.hidePlayer(plugin, hidden)
        }
    }

    @EventHandler
    fun onLoad(e: EntitiesLoadEvent) {
        for (entity in e.entities) seen(entity)
    }

    companion object {
        /** When (epoch ms) a spell's freeze of the entity ends; kept with the entity, so a restart or unload can't leave it locked. */
        @JvmField
        val FROZEN = NamespacedKey("wos", "spell_frozen")

        /** On a player flying by a spell: the fly speed to restore. */
        @JvmField
        val FLYING = NamespacedKey("wos", "spell_fly")

        /** With [FLYING]: the flight is the spell's and goes when it ends. */
        @JvmField
        val FLIGHT_GIVEN = NamespacedKey("wos", "spell_fly_given")

        /** A glide never ends by landing in its first half second, so it can take off from the ground. */
        const val GLIDE_TAKE_OFF_MS: Long = 500

        /** Unlocks a spell's freeze once none of the entity's freezes still runs. */
        private fun thaw(e: Entity) {
            if (!e.isValid) return // unloaded or logged out: put right when seen again
            val pdc = e.persistentDataContainer
            val end = pdc.get(FROZEN, PersistentDataType.LONG)
            if (end == null || System.currentTimeMillis() < end - 50) return
            pdc.remove(FROZEN)
            e.lockFreezeTicks(false)
        }

        /** The entity's own on-ground state (Player's is deprecated: it trusts the client). */
        private fun onGround(e: Entity): Boolean = e.isOnGround

        /**
         * Whether a spell's flight may be taken away again when it ends: only from a survival /
         * adventure player who couldn't fly before.
         */
        @JvmStatic
        fun mayTakeFlight(hadAllowFlight: Boolean, mode: GameMode): Boolean =
            !hadAllowFlight && (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE)

        /** Whether a spell's glide goes on when the game would stop it. */
        @JvmStatic
        fun keepsGliding(endsOnLand: Boolean, sinceStartMs: Long, onGround: Boolean, inWater: Boolean, riding: Boolean): Boolean {
            if (riding) return false
            if (!endsOnLand || sinceStartMs < GLIDE_TAKE_OFF_MS) return true
            return !onGround && !inWater
        }
    }
}
