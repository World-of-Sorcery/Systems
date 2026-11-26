package me.hektortm.wossystems.systems.stats.model

import me.hektortm.wossystems.database.BaseEntity
import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

/**
 * Immutable definition of a player stat tracked by the stats system.
 * When [capped] is `true` the stat value is constrained to [max] by the DAO layer.
 *
 * @param max    the maximum allowed value (relevant only when `capped` is `true`)
 * @param capped whether the stat value is capped at `max`
 */
@Table("stats")
class Stat(
    id: String?,
    @field:Column(defaultValue = "0") val max: Long,
    @field:Column(defaultValue = "FALSE") val capped: Boolean,
) : BaseEntity(id)
