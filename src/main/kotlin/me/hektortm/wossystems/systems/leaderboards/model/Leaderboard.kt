package me.hektortm.wossystems.systems.leaderboards.model

import me.hektortm.wossystems.database.BaseEntity

/**
 * A leaderboard definition: it ranks one stat (`sourceType` "stat",
 * highest first) or one timer's best times ("timer", fastest first) and shows
 * [size] entries. The line format and empty line hold
 * `%rank%`, `%name%`, `%value%`. Rewards are the API's business.
 */
class Leaderboard(
    id: String?,
    val sourceType: String?,
    val sourceId: String?,
    val size: Int,
    val lineFormat: String?,
    val emptyLine: String?,
) : BaseEntity(id) {

    val isTimer: Boolean
        get() = "timer" == sourceType
}
