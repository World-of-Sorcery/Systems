package me.hektortm.wossystems.systems.magic

import com.google.gson.Gson
import com.google.gson.JsonParser
import me.hektortm.wossystems.systems.magic.model.SpellTierTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** XP and levels per spell (magic spec §3.5). */
class SpellLevelsTest {

    @Test
    fun xpBelowTheNextLevelIsKept() {
        assertThat(SpellLevels.add(1, 2.0, 5.0, SPELL)).isEqualTo(SpellLevels.Gain(1, 7.0, listOf()))
    }

    @Test
    fun xpCrossingSeveralLevelsRunsEach() {
        assertThat(SpellLevels.add(1, 0.0, 40.0, SPELL)).isEqualTo(SpellLevels.Gain(3, 5.0, listOf(2, 3)))
    }

    @Test
    fun xpAtTheMaxIsNotKept() {
        assertThat(SpellLevels.add(3, 30.0, 50.0, SPELL)).isEqualTo(SpellLevels.Gain(4, 0.0, listOf(4)))
        assertThat(SpellLevels.add(4, 0.0, 50.0, SPELL)).isEqualTo(SpellLevels.Gain(4, 0.0, listOf()))
    }

    @Test
    fun loweredMax() {
        // Saved at level 6 before staff removed rows: treated as the max, the saved level stays.
        assertThat(SpellLevels.add(6, 3.0, 50.0, SPELL)).isEqualTo(SpellLevels.Gain(6, 0.0, listOf()))
        assertThat(SPELL.at(6).level).isEqualTo(4)
    }

    @Test
    fun aSpellWithoutLevelsNeverLevels() {
        val plain = SpellTierTest.spell("{}", """{"on_cast":[]}""")
        assertThat(SpellLevels.add(1, 0.0, 100.0, plain)).isEqualTo(SpellLevels.Gain(1, 0.0, listOf()))
    }

    @Test
    fun takingXpNeverLowersTheLevel() {
        assertThat(SpellLevels.take(3, 4.0, 10.0)).isEqualTo(SpellLevels.Gain(3, 0.0, listOf()))
        assertThat(SpellLevels.take(3, 14.0, 10.0)).isEqualTo(SpellLevels.Gain(3, 4.0, listOf()))
    }

    @Test
    fun validLevels() {
        assertThat(SpellLevels.validLevel(1, SPELL)).isTrue()
        assertThat(SpellLevels.validLevel(4, SPELL)).isTrue()
        assertThat(SpellLevels.validLevel(0, SPELL)).isFalse()
        assertThat(SpellLevels.validLevel(5, SPELL)).isFalse()
    }

    @Test
    fun progressIsReadSavedAndResetByForgetting() {
        val progress = JsonParser.parseString("""{"ember":{"level":3,"xp":12.5}}""").asJsonObject
        val d = MagicData.fromSession(null, listOf("ember"), progress, MagicDataTest.START)
        assertThat(d.progress("ember")).isEqualTo(MagicData.Progress(3, 12.5))
        assertThat(d.progress("frost")).isEqualTo(MagicData.Progress(1, 0.0)) // unknown: the start
        d.setProgress("ember", MagicData.Progress(4, 0.0))
        assertThat(d.isDirty).isTrue()
        val body = JsonParser.parseString(Gson().toJson(d.body())).asJsonObject
        assertThat(body.getAsJsonObject("spell_progress").getAsJsonObject("ember").get("level").asInt).isEqualTo(4)
        d.forget("ember")
        d.learn("ember")
        assertThat(d.progress("ember")).isEqualTo(MagicData.Progress(1, 0.0))
        assertThat(
            JsonParser.parseString(Gson().toJson(d.body())).asJsonObject
                .getAsJsonObject("spell_progress").getAsJsonObject("ember").get("xp").asDouble,
        ).isZero()
    }

    private companion object {
        /** Levels 1–4: 10 XP to level 2, 25 to 3, 40 to 4. */
        val SPELL = SpellTierTest.spell("""{"levels":[{"xp":10},{"xp":25},{"xp":40}]}""", """{"on_cast":[{"type":"projectile"}]}""")
    }
}
