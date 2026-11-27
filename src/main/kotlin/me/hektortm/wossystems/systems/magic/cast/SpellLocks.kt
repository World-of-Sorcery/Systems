package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.InterListener
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.magic.model.SpellDef
import net.citizensnpcs.api.CitizensAPI
import org.bukkit.Location
import org.bukkit.block.Block
import org.bukkit.entity.Entity
import org.bukkit.entity.Player

/**
 * Spell locks (magic spec §9): the interaction a spell touched (a bound block, a placed
 * custom item's "placed" interaction, or a Citizens NPC's bound interaction) runs its spell
 * rows for the caster, knowing the spell (`InteractionManager.triggerBySpell`). Each
 * lock reacts once per cast. Only interactions with a spell row react at all.
 */
class SpellLocks(private val plugin: WoSSystems, private val hub: DAOHub) {

    /** One place an interaction is bound to, with its key (local cooldowns, once per cast). */
    @JvmRecord
    data class Lock(val interactionId: String, val key: InteractionKey, val where: Location)

    /** The lock at that block (a bound block or a placed item); null when there is none. */
    fun at(b: Block): Lock? {
        val loc = b.location
        val id = hub.interactionDAO.getBound(loc) ?: hub.citemDAO.placedActionAt(loc)
        return if (id == null) null else Lock(id, InterListener.buildKey(loc), loc)
    }

    /** The lock on that entity (an NPC with a bound interaction); null when there is none. */
    fun of(e: Entity): Lock? {
        if (!e.hasMetadata("NPC")) return null
        return try {
            val npc = CitizensAPI.getNPCRegistry().getNPC(e) ?: return null
            val id = hub.interactionDAO.getNpcBound(npc.id)
            if (id == null) null else Lock(id, InteractionKey("npc:" + npc.id), e.location)
        } catch (ex: RuntimeException) {
            null // Citizens missing
        }
    }

    /** The bound blocks and placed items within `reach` blocks of `center` (any interaction). */
    fun near(center: Location, reach: Double): List<Lock> {
        val out = ArrayList<Lock>()
        if (center.world == null) return out
        val r2 = (reach + 1) * (reach + 1)
        for (l in hub.interactionDAO.getAllBlockLocations()) {
            if (l == null || l.world !== center.world || l.distanceSquared(center) > r2) continue
            val id = hub.interactionDAO.getBound(l)
            if (id != null) out.add(Lock(id, InterListener.buildKey(l), l))
        }
        for (a in hub.citemDAO.placedActions()) {
            val l = a.block
            if (l.world !== center.world || l.distanceSquared(center) > r2) continue
            out.add(Lock(a.interactionId, InterListener.buildKey(l), l))
        }
        return out
    }

    /**
     * Runs the lock's spell rows for the caster, unless it already reacted in this cast
     * (`done`: the keys of the locks that did).
     */
    fun hit(lock: Lock?, caster: Player, spell: SpellDef, done: MutableSet<String>) {
        if (lock == null || !done.add(lock.key.key)) return
        val interactions = plugin.interactionManager ?: return
        interactions.triggerBySpell(lock.interactionId, caster, lock.key, spell.id, spell.name(), spell.level)
    }
}
