package me.hektortm.wossystems.systems.citems.model

import me.hektortm.wossystems.database.BaseEntity

/**
 * Immutable record of a custom item (citem) stored in the database.
 *
 * Maps to the `citems` database table. The full [org.bukkit.inventory.ItemStack] is serialised
 * to JSON and persisted in the `data` column; deserialisation is handled by
 * [me.hektortm.wossystems.systems.citems.CitemDAO].
 *
 * @param id   the unique citem ID
 * @param data the JSON-serialised [org.bukkit.inventory.ItemStack]
 */
open class Citem protected constructor(
    id: String?,
    private val data: String?,
) : BaseEntity(id)
