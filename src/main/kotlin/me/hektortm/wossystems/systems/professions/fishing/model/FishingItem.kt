package me.hektortm.wossystems.systems.professions.fishing.model

import me.hektortm.wossystems.database.BaseEntity
import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

@Table("fishing")
class FishingItem(
    id: String?,
    /** Stored as 'citem_id' to match the existing column name. */
    @field:Column(name = "citem_id", notNull = true) val citem: String?,
    /** Stored as 'catch_interaction'. */
    @field:Column(name = "catch_interaction") val interaction: String?,
    /** Comma-separated region list stored as TEXT. */
    @field:Column(type = "TEXT") val regions: List<String>,
    @field:Column(notNull = true) val rarity: String?,
) : BaseEntity(id)
