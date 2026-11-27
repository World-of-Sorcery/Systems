package me.hektortm.wossystems.systems.interactions

import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.systems.cscreens.CscreenRules
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Unit tests for [SpellHits]: which rows are spell rows, which spell matches, the hit's values. */
class SpellHitsTest {

    @Test
    fun aRowWithASpellConditionIsASpellRow() {
        assertThat(SpellHits.isSpellRow(listOf(Condition("has_permission", "x", null), Condition("hit_by_spell", "fireball", null)))).isTrue()
        assertThat(SpellHits.isSpellRow(listOf(Condition("NOT_HIT_BY_SPELL", "frost", null)))).isTrue()
        assertThat(SpellHits.isSpellRow(listOf(Condition("has_spell", "fireball", null)))).isFalse()
        assertThat(SpellHits.isSpellRow(listOf())).isFalse()
    }

    @Test
    fun anEmptyValueOrStarMatchesAnySpell() {
        assertThat(SpellHits.matches("", "fireball")).isTrue()
        assertThat(SpellHits.matches("*", "fireball")).isTrue()
        assertThat(SpellHits.matches(null, "fireball")).isTrue()
        assertThat(SpellHits.matches(" Fireball ", "fireball")).isTrue()
        assertThat(SpellHits.matches("frost", "fireball")).isFalse()
    }

    @Test
    fun withoutASpellHitNothingMatches() {
        assertThat(SpellHits.matches("", null)).isFalse()
        assertThat(SpellHits.spell(null)).isNull()
    }

    @Test
    fun theHitsValuesFillTheHitPlaceholders() {
        val values = SpellHits.values("fireball", "Fireball", 3)
        assertThat(SpellHits.spell(values)).isEqualTo("fireball")
        assertThat(CscreenRules.fillInputs("say {hit.spell_name} ({hit.spell}) level {hit.level}, {hit.nope} {input.x}", values))
            .isEqualTo("say Fireball (fireball) level 3, {hit.nope} ")
    }
}
