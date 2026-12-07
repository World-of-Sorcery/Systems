package me.hektortm.wossystems.systems.interactions.model


class InteractionParticles(
    /** FK → interactions.id */
    val interactionId: String?,
    private val description: String?,
    val behaviour: String?, // "break" or "continue"
    val matchType: String?, // "all" or "one"
    val particleId: Int,
    val particle: String?,
    val particleColor: String?,
)
