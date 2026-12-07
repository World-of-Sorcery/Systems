package me.hektortm.wossystems.systems.interactions.model


class InteractionHologram(
    /** FK → interactions.id */
    val interactionId: String?,
    val hologramID: Int,
    private val description: String?,
    val behaviour: String?, // "break" or "continue"
    val matchType: String?, // "all" or "one"
    val hologram: List<String>,
    val settings: String?,
)
