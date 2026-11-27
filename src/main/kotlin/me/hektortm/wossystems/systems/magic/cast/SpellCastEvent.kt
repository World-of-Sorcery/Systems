package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.model.SpellDef
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/** A spell was cast (after its checks; quest events and other plugins listen). */
class SpellCastEvent(
    @get:JvmName("caster") val caster: Player,
    @get:JvmName("spell") val spell: SpellDef,
    private val where: Location,
) : Event() {

    /** Where it was cast (a copy). */
    fun where(): Location = where.clone()

    override fun getHandlers(): HandlerList = HANDLERS

    companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        fun getHandlerList(): HandlerList = HANDLERS
    }
}
