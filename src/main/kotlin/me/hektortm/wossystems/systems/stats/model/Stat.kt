package me.hektortm.wossystems.systems.stats.model

import me.hektortm.wossystems.database.BaseEntity

/**
 * Immutable definition of a player stat tracked by the stats system.
 * When [capped] is `true` the stat value is constrained to [max] by the DAO layer.
 *
 * @param max    the maximum allowed value (relevant only when `capped` is `true`)
 * @param capped whether the stat value is capped at `max`
 */
class Stat(
    id: String?,
    val max: Long,
    val capped: Boolean,
) : BaseEntity(id)
