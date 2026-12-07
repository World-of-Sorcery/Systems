package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.model.SpellDef
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/** A player reached a new level of a spell (one event per level; quest events listen, part 5). */
class SpellLevelUpEvent(
    val player: Player,
    val spell: SpellDef,
    val level: Int,
) : Event() {

    override fun getHandlers(): HandlerList = HANDLERS

    companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        fun getHandlerList(): HandlerList = HANDLERS
    }
}
