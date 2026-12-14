package me.hektortm.wossystems.systems.fishing.model

import me.hektortm.wossystems.database.BaseEntity

/** One catch of the fishing pool (`/v1/content/fishing`). */
class FishingItem(
    id: String?,
    /** The custom item that is caught (API field `citem_id`). */
    val citem: String,
    val rarity: Rarity,
    /** Share in a cast, at least 1. */
    val weight: Int,
    val amountMin: Int,
    val amountMax: Int,
    /** Regions the catch is limited to; empty = everywhere. */
    val regions: List<String>,
    /** `all` or `one`: how the catch's conditions combine. */
    val matchtype: String,
    /** Action lines run after the catch. */
    val commands: List<String>,
    /** Size range in cm; both set or both `null`. */
    val sizeMin: Double?,
    val sizeMax: Double?,
    val xp: Int,
    val minLevel: Int,
    /** Id of its journal category (see [FishingCategory]); empty = none. It may name one the settings no longer have. */
    val category: String = "",
    /** Per-fish uncaught journal hints (all off by default; unlockable via conditions). */
    val hints: FishHints = FishHints(),
): BaseEntity(id)
