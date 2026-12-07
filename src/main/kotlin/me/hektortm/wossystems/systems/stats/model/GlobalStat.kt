package me.hektortm.wossystems.systems.stats.model

import me.hektortm.wossystems.database.BaseEntity

/**
 * Immutable definition and current value of a server-wide global stat.
 * When [capped] is `true` the value is constrained to [max] by the DAO layer.
 *
 * @param value  the realm's value when the definitions were loaded (StatsDAO keeps the live one)
 * @param max    the maximum allowed value (relevant only when `capped` is `true`)
 * @param capped whether the stat value is capped at `max`
 */
class GlobalStat(
    id: String?,
    val value: Long,
    val max: Long,
    val capped: Boolean,
) : BaseEntity(id) {

    /** Definition only: the value is 0. */
    constructor(id: String?, max: Long, capped: Boolean) : this(id, 0L, max, capped)
}
