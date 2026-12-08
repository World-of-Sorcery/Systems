package me.hektortm.wossystems.systems.magic.cast

import org.bukkit.entity.LivingEntity
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityDeathEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * "No fall damage" of a push (magic spec §3.3): the entity's next fall damage is cancelled,
 * for a number of seconds or until it lands (on the ground again after half a second).
 * Kept only in memory: death, logout and a restart end it.
 */
class FallGuard(private val plugin: Plugin) : Listener {

    private data class Guard(val from: Long, val until: Long)

    private val guards: MutableMap<UUID, Guard> = ConcurrentHashMap()

    fun start() {
        plugin.server.scheduler.runTaskTimer(plugin, Runnable { check() }, 5L, 5L)
    }

    fun protect(e: LivingEntity, seconds: Double) {
        val now = System.currentTimeMillis()
        guards[e.uniqueId] = Guard(now, now + Math.round(seconds * 1000))
    }

    private fun check() {
        val now = System.currentTimeMillis()
        val it = guards.entries.iterator()
        while (it.hasNext()) {
            val g = it.next()
            val e = plugin.server.getEntity(g.key)
            if (e == null || !e.isValid || now > g.value.until || (now - g.value.from > LAND_AFTER_MS && e.isOnGround)) {
                it.remove()
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onFall(e: EntityDamageEvent) {
        if (e.cause != EntityDamageEvent.DamageCause.FALL) return
        if (guards.remove(e.entity.uniqueId) != null) e.isCancelled = true
    }

    @EventHandler
    fun onDeath(e: EntityDeathEvent) {
        guards.remove(e.entity.uniqueId)
    }

    @EventHandler
    fun onQuit(e: PlayerQuitEvent) {
        guards.remove(e.player.uniqueId)
    }

    private companion object {
        const val LAND_AFTER_MS = 500L
    }
}
