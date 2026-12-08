package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.MagicText
import org.bukkit.damage.DamageType
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.PlayerQuitEvent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Death messages naming the spell (magic spec §3.4, §8): "X was struck by Ember Bolt from
 * Y". Kill credit itself comes from Paper (the caster is the damage's causing entity).
 */
class SpellDeaths : Listener {

    private data class Hit(val caster: String, val self: Boolean, val spell: String, val at: Long)

    private val last: MutableMap<UUID, Hit> = ConcurrentHashMap()

    /** Remembers a spell hit just before it is dealt. */
    fun remember(victim: LivingEntity, caster: Player, spellName: String) {
        if (victim is Player) {
            last[victim.uniqueId] = Hit(caster.name, victim === caster, spellName, System.currentTimeMillis())
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onDeath(e: PlayerDeathEvent) {
        val victim = e.entity
        val hit = last.remove(victim.uniqueId)
        val cause = victim.lastDamageCause
        if (hit == null || cause == null || System.currentTimeMillis() - hit.at > 2000 ||
            cause.damageSource.damageType != DamageType.MAGIC
        ) return
        e.deathMessage(MagicText.component(if (hit.self) "death.spell_self" else "death.spell",
            "%victim%", victim.name, "%spell%", hit.spell, "%caster%", hit.caster))
    }

    @EventHandler
    fun onQuit(e: PlayerQuitEvent) {
        last.remove(e.player.uniqueId)
    }
}
