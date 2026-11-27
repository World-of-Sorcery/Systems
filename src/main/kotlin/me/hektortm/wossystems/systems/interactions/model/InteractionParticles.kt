package me.hektortm.wossystems.systems.interactions.model

import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

@Table("inter_particles")
class InteractionParticles(
    /** FK → interactions.id */
    @field:Column(name = "id", primaryKey = true, notNull = true) val interactionId: String?,
    @field:Column(name = "description") private val description: String?,
    @field:Column(notNull = true) val behaviour: String?, // "break" or "continue"
    @field:Column(name = "matchtype", notNull = true) val matchType: String?, // "all" or "one"
    @field:Column(name = "particle_id", notNull = true) val particleId: Int,
    @field:Column(notNull = true) val particle: String?,
    @field:Column(name = "particle_color") val particleColor: String?,
)
