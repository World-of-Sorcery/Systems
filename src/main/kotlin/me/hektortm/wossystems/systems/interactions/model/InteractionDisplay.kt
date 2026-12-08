package me.hektortm.wossystems.systems.interactions.model

import me.hektortm.wossystems.systems.interactions.DisplaySettings

/** One display entity of an interaction (a block, an item or a custom item shown at every binding). */
class InteractionDisplay(
    val interactionId: String?,
    val displayID: Int,
    val behaviour: String?, // "break" or "continue"
    val matchType: String?, // "all" or "one"
    rawSettings: String?,
) {
    /** The settings as stored; a change here means the display must be drawn again. */
    val rawSettings: String = rawSettings ?: ""
    val settings: DisplaySettings = DisplaySettings.parse(rawSettings)
}
