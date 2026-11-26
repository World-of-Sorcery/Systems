package me.hektortm.wossystems.text

enum class Icons(val icon: String) {

    MYTHIC(""),
    ANCIENT(""),
    LEGENDARY(""),
    EPIC(""),
    RARE(""),
    UNCOMMON(""),
    COMMON(""),

    INGREDIENT(""),
    COLLECTABLE(""),
    POTION(""),
    BOUND(""),
    FOOD(""),
    QUEST(""),
    WEARABLE(""),
    MAGIC(""),
    SIGNED_BY(""),
    TIME(""),

    MAGIC_CHARM(""),
    MAGIC_HEX(""),
    MAGIC_CURSE(""),
    MAGIC_DARK(""),
    MAGIC_SINISTER(""),
    MAGIC_UTILITY(""),
    MAGIC_DEFENSE(""),
    MAGIC_COMBAT(""),

    RANK_HEADSTAFF(""),
    RANK_SR(""),
    RANK_STAFF(""),
    RANK_JR(""),
    RANK_DEV(""),
    RANK_MOD(""),

    BANNER("");

    companion object {
        @JvmStatic
        fun getIconByName(name: String?): String? {
            if (name.isNullOrEmpty()) {
                return null
            }

            val trimmedName = name.trim()

            for (icon in entries) {
                if (icon.name.equals(trimmedName, ignoreCase = true)) {
                    return icon.icon
                }
            }

            return null
        }
    }
}
