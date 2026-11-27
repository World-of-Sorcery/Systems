package me.hektortm.wossystems.systems.interactions.model

import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

@Table("inter_actions")
class InteractionAction(
    /** FK → interactions.id */
    @field:Column(name = "id", primaryKey = true, notNull = true) val interactionId: String?,
    @field:Column(name = "description") private val description: String?,
    @field:Column(name = "behaviour", notNull = true) val behaviour: String?, // "break" or "continue"
    @field:Column(name = "matchtype", notNull = true) val matchType: String?,
    @field:Column(name = "action_id", primaryKey = true) val actionId: Int,
    @field:Column(type = "TEXT", notNull = true) val actions: List<String>,
)
