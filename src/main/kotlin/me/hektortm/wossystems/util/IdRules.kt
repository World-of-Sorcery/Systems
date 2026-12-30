package me.hektortm.wossystems.util

/**
 * How a stat, unlockable or cooldown behaves, read from the prefixes of its id (in any order at
 * the front: `global_weekly_fish`). The API (internal/idrules) and the portal
 * (src/lib/id-prefixes.ts) have the same rules: a prefix added here belongs there too.
 *
 * @param global     one for the whole realm instead of one per player
 * @param period     cleared at the start of each one; null: never
 * @param present    a cooldown that only runs while the player is online
 * @param temp       gone when the player leaves the network
 * @param tempRemove taking the unlockable away lasts until the player rejoins
 */
data class IdRules(
    val global: Boolean = false,
    val period: Period? = null,
    val present: Boolean = false,
    val temp: Boolean = false,
    val tempRemove: Boolean = false,
) {

    /** A reset; `key` is its prefix without the `_` and its name in the API. */
    enum class Period(val key: String) { DAILY("daily"), WEEKLY("weekly"), MONTHLY("monthly"), YEARLY("yearly") }

    companion object {
        private val NONE = IdRules()

        fun of(id: String?): IdRules {
            var rest = id ?: return NONE
            var rules = NONE
            while (true) {
                val period = Period.entries.firstOrNull { rest.startsWith(it.key + "_") }
                val word: String
                when {
                    period != null -> {
                        word = period.key
                        if (rules.period == null) rules = rules.copy(period = period)
                    }
                    rest.startsWith("global_") -> {
                        word = "global"
                        rules = rules.copy(global = true)
                    }
                    rest.startsWith("present_") -> {
                        word = "present"
                        rules = rules.copy(present = true)
                    }
                    rest.startsWith("temp_") -> {
                        word = "temp"
                        rules = rules.copy(temp = true)
                    }
                    rest.startsWith("tempremove_") -> {
                        word = "tempremove"
                        rules = rules.copy(tempRemove = true)
                    }
                    else -> return rules
                }
                rest = rest.substring(word.length + 1)
            }
        }
    }
}
