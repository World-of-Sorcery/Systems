package me.hektortm.wossystems.systems.interactions

import me.hektortm.wossystems.condition.Condition

/**
 * Spell locks (magic spec §9): an interaction row with a `hit_by_spell` or
 * `not_hit_by_spell` condition is a *spell row*. It runs only when a spell
 * hits the interaction's block, NPC or placed item, never on a click or any other
 * trigger; the other rows never run on a spell hit. While the row runs, the spell is
 * known as `{hit.spell}`, `{hit.spell_name}` and `{hit.level}`.
 */
object SpellHits {

    const val HIT_BY = "hit_by_spell"
    const val NOT_HIT_BY = "not_hit_by_spell"

    /** Keys of the run's local values (filled like a custom screen's inputs). */
    const val SPELL = "hit.spell"
    const val SPELL_NAME = "hit.spell_name"
    const val LEVEL = "hit.level"

    /** The local values of a run started by that spell hitting the interaction. */
    @JvmStatic
    fun values(spellId: String, spellName: String, level: Int): Map<String, String> =
        java.util.Map.of(SPELL, spellId, SPELL_NAME, spellName, LEVEL, level.toString())

    /** The spell that hit, if the run's values are a spell hit's. */
    @JvmStatic
    fun spell(values: Map<String, String>?): String? = values?.get(SPELL)

    /** Whether a row with these conditions is a spell row. */
    @JvmStatic
    fun isSpellRow(conditions: List<Condition>): Boolean {
        for (c in conditions) {
            val name = c.name?.lowercase(java.util.Locale.ROOT) ?: ""
            if (HIT_BY == name || NOT_HIT_BY == name) return true
        }
        return false
    }

    /**
     * Whether the spell that hit (`hit`, null: no spell hit) is the one the condition
     * names: an empty value or `*` means any spell.
     */
    @JvmStatic
    fun matches(wanted: String?, hit: String?): Boolean {
        if (hit == null) return false
        val w = wanted?.trim { it <= ' ' } ?: ""
        return w.isEmpty() || "*" == w || w.equals(hit, ignoreCase = true)
    }
}
