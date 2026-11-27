package me.hektortm.wossystems.systems.interactions.model

import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

@Table("inter_holograms")
class InteractionHologram(
    /** FK → interactions.id */
    @field:Column(name = "interaction_id", primaryKey = true, notNull = true) val interactionId: String?,
    @field:Column(name = "hologram_id") val hologramID: Int,
    @field:Column(name = "description") private val description: String?,
    @field:Column(notNull = true) val behaviour: String?, // "break" or "continue"
    @field:Column(name = "matchtype", notNull = true) val matchType: String?, // "all" or "one"
    @field:Column(type = "TEXT", notNull = true) val hologram: List<String>,
    @field:Column(type = "JSON", name = "settings") val settings: String?,
)
