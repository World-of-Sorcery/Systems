package me.hektortm.wossystems.systems.cosmetic.model

import me.hektortm.wossystems.database.BaseEntity

/**
 * Definition of a cosmetic item.
 * The composite primary key is (id, type).
 *
 * @param type second part of the composite PK alongside `id`
 */
class Cosmetic(
    id: String?,
    val type: String?,
    val display: String?,
    val description: String?,
    val permission: String?,
) : BaseEntity(id)
