package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.model.SpellDef
import org.bukkit.Location
import org.bukkit.block.Block
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * A spell's shape hit something: an entity (also an NPC, which spells never harm — spell
 * locks react to it), or a block. Spell locks are run by the cast itself ([SpellLocks]);
 * quest events may listen (part 5).
 */
class SpellHitEvent(
    @get:JvmName("caster") val caster: Player,
    @get:JvmName("spell") val spell: SpellDef,
    @get:JvmName("entity") val entity: Entity?,
    @get:JvmName("block") val block: Block?,
    private val at: Location,
) : Event() {

    /** Where it hit (a copy). */
    fun at(): Location = at.clone()

    override fun getHandlers(): HandlerList = HANDLERS

    companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        fun getHandlerList(): HandlerList = HANDLERS
    }
}
