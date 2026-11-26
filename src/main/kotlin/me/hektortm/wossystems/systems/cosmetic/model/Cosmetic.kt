package me.hektortm.wossystems.systems.cosmetic.model

import me.hektortm.wossystems.database.BaseEntity
import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

/**
 * Definition of a cosmetic item.
 * The composite primary key is (id, type).
 *
 * @param type second part of the composite PK alongside `id`
 */
@Table("cosmetics")
class Cosmetic(
    id: String?,
    @field:Column(primaryKey = true, notNull = true) val type: String?,
    @field:Column(notNull = true) val display: String?,
    @field:Column val description: String?,
    @field:Column val permission: String?,
) : BaseEntity(id)
