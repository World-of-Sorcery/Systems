package me.hektortm.wossystems.systems.interactions.model


class InteractionAction(
    /** FK → interactions.id */
    val interactionId: String?,
    private val description: String?,
    val behaviour: String?, // "break" or "continue"
    val matchType: String?,
    val actionId: Int,
    val actions: List<String>,
)
