package me.hektortm.wossystems.systems.interactions.model

import me.hektortm.wossystems.database.BaseEntity
import org.bukkit.Location

/**
 * The interactions table only stores the id.
 * Actions, holograms, displays, particles, bound blocks and NPCs are loaded
 * from their own child tables via joins.
 */
class Interaction(
    interactionId: String?,
    // These are loaded via child-table joins, not stored in the interactions row.
    val actions: List<InteractionAction>,
    val holograms: List<InteractionHologram>,
    val displays: List<InteractionDisplay>,
    val particles: List<InteractionParticles>,
    val blockLocations: MutableList<Location>,
    val npcIDs: MutableList<Int>,
    /** How bound NPCs look to the players whose row conditions pass. */
    val npcLooks: List<InteractionNpcLook> = emptyList(),
) : BaseEntity(interactionId) {

    val interactionId: String?
        get() = id

    /**
     * True when one of the displays runs the interaction itself (by being
     * walked into or clicked): then clicking the bound block or NPC does
     * nothing. It counts whether or not that display is currently shown.
     */
    val isTouchOnly: Boolean
        get() = displays.any { it.settings.touch.enabled() }
}
