package me.hektortm.wossystems.systems.cooldowns.model

import me.hektortm.wossystems.database.BaseEntity
import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

/**
 * Immutable definition of a cooldown type managed by the cooldown system.
 *
 * Each cooldown definition specifies a duration and optional interaction IDs that are
 * triggered when the cooldown is started ([start_interaction]) or expires
 * ([end_interaction]). Player-specific cooldown state (start times) lives in the
 * player's session.
 *
 * @param duration          the cooldown length in seconds
 * @param start_interaction the interaction ID triggered when the cooldown begins; may be `null`
 * @param end_interaction   the interaction ID triggered when the cooldown expires; may be `null`
 */
@Table("cooldowns")
class Cooldown(
    id: String?,
    @field:Column val duration: Long,
    @field:Column(name = "start_interaction") val start_interaction: String?,
    @field:Column(name = "end_interaction") val end_interaction: String?,
) : BaseEntity(id)
