package me.hektortm.wossystems.systems.unlockables.model

import me.hektortm.wossystems.database.BaseEntity
import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

/**
 * Immutable definition of a player unlockable flag.
 *
 * An unlockable is a boolean flag that can be permanently or temporarily granted to a
 * player and is checked by the condition system.
 *
 * @param isTemp `true` if this is a temporary unlockable (cleared when the player quits)
 */
@Table("unlockables")
class Unlockable @JvmOverloads constructor(
    id: String?,
    @field:Column(defaultValue = "FALSE") val isTemp: Boolean = false,
) : BaseEntity(id)
