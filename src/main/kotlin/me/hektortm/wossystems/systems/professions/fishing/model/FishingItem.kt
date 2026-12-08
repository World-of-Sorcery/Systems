package me.hektortm.wossystems.systems.professions.fishing.model

import me.hektortm.wossystems.database.BaseEntity

class FishingItem(
    id: String?,
    /** Stored as 'citem_id' to match the existing column name. */
    val citem: String?,
    /** Stored as 'catch_interaction'. */
    val interaction: String?,
    /** Comma-separated region list stored as TEXT. */
    val regions: List<String>,
    val rarity: String?,
) : BaseEntity(id)
