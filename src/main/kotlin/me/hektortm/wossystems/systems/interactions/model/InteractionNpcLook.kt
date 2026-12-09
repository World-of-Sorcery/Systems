package me.hektortm.wossystems.systems.interactions.model

import me.hektortm.wossystems.systems.interactions.npclook.NpcLookSettings

/** How a bound NPC looks to the players whose conditions on this row pass. */
class InteractionNpcLook(
    val interactionId: String?,
    val npcLookId: Int,
    val behaviour: String?, // "break" or "continue"
    val matchType: String?, // "all" or "one"
    rawSettings: String?,
) {
    /** The settings as stored. */
    val rawSettings: String = rawSettings ?: ""
    val settings: NpcLookSettings = NpcLookSettings.parse(rawSettings)
}
