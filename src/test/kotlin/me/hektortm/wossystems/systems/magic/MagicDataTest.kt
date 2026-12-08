package me.hektortm.wossystems.systems.magic

import com.google.gson.Gson
import com.google.gson.JsonParser
import me.hektortm.wossystems.systems.magic.model.MagicSettings
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class MagicDataTest {

    @Test
    fun readsTheSpellbookSettings() {
        val s = MagicSettings.parse(
            JsonParser.parseString(
                """{"xp_bar_full":"bar_full","xp_bar_empty":"bar_empty","mastered_tooltip":"gold",""" +
                    """"book_background":"book_bg","picker_background":"picker_bg"}""",
            ).asJsonObject,
        )
        assertThat(s.xpBarFull).isEqualTo("bar_full")
        assertThat(s.xpBarEmpty).isEqualTo("bar_empty")
        assertThat(s.masteredTooltip).isEqualTo("gold")
        assertThat(s.bookBackground).isEqualTo("book_bg")
        assertThat(s.pickerBackground).isEqualTo("picker_bg")
        assertThat(START.xpBarFull).isEmpty()
        assertThat(START.xpBarEmpty).isEmpty()
        assertThat(START.masteredTooltip).isEmpty()
        assertThat(START.bookBackground).isEmpty()
        assertThat(START.pickerBackground).isEmpty()
    }

    @Test
    fun aNewPlayerStartsFromTheSettings() {
        val d = fresh()
        assertThat(d.mana).isEqualTo(40.0)
        assertThat(d.baseMax).isEqualTo(120.0)
        assertThat(d.baseRegen).isEqualTo(3.0)
        assertThat(d.wand).isNull()
        assertThat(d.loadout()).hasSize(16).containsOnly("")
        assertThat(d.isDirty).isFalse()
    }

    @Test
    fun readsTheSession() {
        val magic = JsonParser.parseString(
            """{"mana":5.5,"max_mana":100,"mana_regen":2,"wand":{"color":"#A1B2C3","skin":"oak"},"loadout":["ember","","frost"]}""",
        ).asJsonObject
        val d = MagicData.fromSession(magic, listOf("ember", "frost"), null, START)
        assertThat(d.mana).isEqualTo(5.5)
        assertThat(d.wand).isEqualTo(MagicData.Wand("#A1B2C3", "oak"))
        assertThat(d.loadout()[2]).isEqualTo("frost")
        assertThat(d.loadout()[15]).isEmpty()
        assertThat(d.spells()).containsExactly("ember", "frost")
    }

    @Test
    fun learningFillsTheFirstFreeSlotAndForgettingClearsIt() {
        val d = fresh()
        assertThat(d.learn("ember")).isTrue()
        assertThat(d.learn("ember")).isFalse()
        assertThat(d.learn("frost")).isTrue()
        assertThat(d.loadout()[0]).isEqualTo("ember")
        assertThat(d.loadout()[1]).isEqualTo("frost")
        d.select(0, 1)
        assertThat(d.selected).isEqualTo("frost")
        assertThat(d.forget("frost")).isTrue()
        assertThat(d.loadout()[1]).isEmpty()
        assertThat(d.selected).isNull()
        assertThat(d.isDirty).isTrue()
    }

    @Test
    fun theBodyIsWhatTheApiTakes() {
        val d = fresh()
        d.learn("ember")
        var o = JsonParser.parseString(Gson().toJson(d.body())).asJsonObject
        assertThat(o.get("mana").asDouble).isEqualTo(40.0)
        assertThat(o.get("max_mana").asDouble).isEqualTo(120.0)
        assertThat(o.get("mana_regen").asDouble).isEqualTo(3.0)
        // Gson leaves a null out; wos-api reads a missing wand as "no wand".
        assertThat(o.get("wand") == null || o.get("wand").isJsonNull).isTrue()
        assertThat(o.getAsJsonArray("loadout")).hasSize(16)
        d.wand = MagicData.Wand("#010203", "")
        o = JsonParser.parseString(Gson().toJson(d.body())).asJsonObject
        assertThat(o.getAsJsonObject("wand").get("color").asString).isEqualTo("#010203")
    }

    @Test
    fun manaFollowsTheAttributes() {
        val d = fresh()
        d.mana = 120.0
        d.setItemAttributes(MagicAttributes(-50.0, 1.0, 0.0, 0.0))
        assertThat(d.max).isEqualTo(70.0)
        assertThat(d.mana).isEqualTo(70.0) // cut to the new max
        assertThat(d.regen).isEqualTo(4.0)
    }

    @Test
    fun spellBonusesAddUpReplaceByKeyAndEnd() {
        val d = fresh()
        val now = 1_000_000L
        d.spellBonus("a", MagicAttributes(50.0, 0.0, 0.0, 0.0), now + 5_000)
        d.spellBonus("b", MagicAttributes(0.0, 1.0, 10.0, 0.0), now + 2_000)
        assertThat(d.attributes(now)).isEqualTo(MagicAttributes(50.0, 1.0, 10.0, 0.0))
        d.spellBonus("a", MagicAttributes(20.0, 0.0, 0.0, 0.0), now + 5_000) // the same key replaces
        assertThat(d.attributes(now)).isEqualTo(MagicAttributes(20.0, 1.0, 10.0, 0.0))
        assertThat(d.attributes(now + 3_000)).isEqualTo(MagicAttributes(20.0, 0.0, 0.0, 0.0))
        assertThat(d.attributes(now + 6_000)).isEqualTo(MagicAttributes.NONE)
    }

    companion object {
        val START: MagicSettings = MagicSettings.parse(
            JsonParser.parseString("""{"start_mana":40,"start_max_mana":120,"start_mana_regen":3}""").asJsonObject,
        )

        /** A player without magic data yet. */
        private fun fresh(): MagicData = MagicData.fromSession(null, listOf(), null, START)
    }
}
