package me.hektortm.wossystems.systems.fishing.model

/** Catch rarities, lowest first (the API stores them lowercase). */
enum class Rarity {
    COMMON, UNCOMMON, RARE, EPIC, LEGENDARY, ANCIENT, MYTHIC;

    /** The lowercase form the API stores. */
    val key: String get() = name.lowercase()

    companion object {
        /** Case-insensitive, trimmed; `null`, blank or unknown text is [COMMON]. */
        fun of(text: String?): Rarity {
            val t = text?.trim() ?: return COMMON
            return entries.firstOrNull { it.name.equals(t, ignoreCase = true) } ?: COMMON
        }
    }
}
