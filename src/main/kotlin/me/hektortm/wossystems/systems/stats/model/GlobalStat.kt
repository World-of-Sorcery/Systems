package me.hektortm.wossystems.systems.stats.model

import me.hektortm.wossystems.database.BaseEntity
import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

/**
 * Immutable definition and current value of a server-wide global stat.
 * When [capped] is `true` the value is constrained to [max] by the DAO layer.
 *
 * @param value  the realm's value when the definitions were loaded (StatsDAO keeps the live one)
 * @param max    the maximum allowed value (relevant only when `capped` is `true`)
 * @param capped whether the stat value is capped at `max`
 */
@Table("global_stats")
class GlobalStat(
    id: String?,
    @field:Column(defaultValue = "0") val value: Long,
    @field:Column(defaultValue = "0") val max: Long,
    @field:Column(defaultValue = "FALSE") val capped: Boolean,
) : BaseEntity(id) {

    /** Definition only: the value is 0. */
    constructor(id: String?, max: Long, capped: Boolean) : this(id, 0L, max, capped)
}
