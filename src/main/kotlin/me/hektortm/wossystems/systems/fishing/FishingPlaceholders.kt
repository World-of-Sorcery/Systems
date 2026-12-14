package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.systems.fishing.model.FishingSettings
import me.hektortm.wossystems.systems.fishing.model.JournalEntry

/**
 * The text of `{fishing.level|xp|journal|journal_total}` (spec "Placeholders"): the player's fishing
 * level and XP stat, how many kinds of catch they have in their journal, and how many catches exist.
 * Null for a key fishing doesn't have (left as written).
 */
object FishingPlaceholders {

    /**
     * @param xp      the player's value of the settings' XP stat; only asked for `level` / `xp` while levels are on
     * @param journal the player's journal rows; only asked for `journal`
     * @param catches the ids of the catches that exist now; only asked for `journal` and `journal_total`
     */
    fun value(
        key: String,
        settings: FishingSettings,
        xp: () -> Long,
        journal: () -> Map<String, JournalEntry>,
        catches: () -> Collection<String>,
    ): String? = when (key) {
        "level" -> (if (settings.levelsOn) FishingRules.level(xp(), settings.levels) else 1).toString()
        "xp" -> (if (settings.levelsOn) xp() else 0L).toString()
        "journal" -> {
            val existing = catches().toHashSet()
            journal().count { (id, entry) -> id in existing && entry.caught > 0 }.toString()
        }
        "journal_total" -> catches().toHashSet().size.toString()
        else -> null
    }
}
