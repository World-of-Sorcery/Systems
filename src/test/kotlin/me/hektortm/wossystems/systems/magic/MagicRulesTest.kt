package me.hektortm.wossystems.systems.magic

import me.hektortm.wossystems.systems.magic.model.MagicSettings
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.awt.Color
import java.util.Random

class MagicRulesTest {

    @Test
    fun attributesAddUpAndFollowTheSlot() {
        val json = """{"slot":"main_hand","max_mana":20,"mana_regen":1.5,"cooldown_reduction":10,"spell_damage":25}"""
        val held = MagicAttributes.parse(json, "main_hand")
        assertThat(held).isEqualTo(MagicAttributes(20.0, 1.5, 10.0, 25.0))
        assertThat(MagicAttributes.parse(json, "armor")).isEqualTo(MagicAttributes.NONE)
        val any = MagicAttributes.parse("""{"slot":"any","max_mana":5}""", "off_hand")
        assertThat(held + any).isEqualTo(MagicAttributes(25.0, 1.5, 10.0, 25.0))
        assertThat(MagicAttributes.parse("not json", "main_hand")).isEqualTo(MagicAttributes.NONE)
        assertThat(MagicAttributes.parse(null, "main_hand")).isEqualTo(MagicAttributes.NONE)
    }

    @Test
    fun manaRules() {
        val a = MagicAttributes(20.0, 1.0, 0.0, 0.0)
        assertThat(MagicRules.effectiveMax(100.0, a)).isEqualTo(120.0)
        assertThat(MagicRules.effectiveRegen(2.0, a)).isEqualTo(3.0)
        assertThat(MagicRules.clampMana(130.0, 120.0)).isEqualTo(120.0)
        assertThat(MagicRules.clampMana(-1.0, 120.0)).isZero()
        assertThat(MagicRules.regenStep(118.0, 120.0, 3.0, 1.0)).isEqualTo(120.0)
        assertThat(MagicRules.regenStep(50.0, 120.0, 3.0, 1.0)).isEqualTo(53.0)
    }

    @Test
    fun cooldownAndDamageScale() {
        assertThat(MagicRules.cooldownMillis(2.0, 0.0)).isEqualTo(2000L)
        assertThat(MagicRules.cooldownMillis(2.0, 25.0)).isEqualTo(1500L)
        assertThat(MagicRules.cooldownMillis(10.0, 95.0)).isEqualTo(2000L) // capped at 80 %
        assertThat(MagicRules.damage(4.0, 50.0)).isEqualTo(6.0)
        assertThat(MagicRules.damage(4.0, -200.0)).isZero()
    }

    @Test
    fun wandColourStaysInsideTheRange() {
        val r = MagicSettings.ColorRange(200.0, 240.0, 60.0, 80.0, 70.0, 90.0)
        val random = Random(7)
        repeat(1000) {
            val hex = MagicRules.wandColor(r, random)
            assertThat(hex).matches("#[0-9A-F]{6}")
            val c = Color.decode(hex)
            val hsb = Color.RGBtoHSB(c.red, c.green, c.blue, null)
            assertThat(hsb[0] * 360).isBetween(199.0f, 241.0f)
            assertThat(hsb[1] * 100).isBetween(59.0f, 81.0f)
            assertThat(hsb[2] * 100).isBetween(69.0f, 91.0f)
        }
        // A hue range that wraps past 360 (reds): min > max is not allowed by the API; equal works.
        val red = MagicSettings.ColorRange(0.0, 0.0, 100.0, 100.0, 100.0, 100.0)
        assertThat(MagicRules.wandColor(red, Random(1))).isEqualTo("#FF0000")
    }

    @Test
    fun loadoutAndKeys() {
        val loadout = Array(16) { "" }
        loadout[0] = "ember"
        assertThat(MagicRules.firstFreeSlot(loadout)).isEqualTo(1)
        loadout.fill("x")
        assertThat(MagicRules.firstFreeSlot(loadout)).isEqualTo(-1)
        assertThat(MagicRules.keyOf(0, 0)).isEqualTo(2)
        assertThat(MagicRules.keyOf(4, 4)).isEqualTo(1)
        for (wand in 0 until 9) {
            for (pos in 0 until 8) {
                assertThat(MagicRules.posOf(MagicRules.keyOf(pos, wand) - 1, wand)).isEqualTo(pos)
            }
            assertThat(MagicRules.posOf(wand, wand)).isEqualTo(-1)
        }
    }

    @Test
    fun manaText() {
        assertThat(MagicRules.manaText(80.4)).isEqualTo("80")
        assertThat(MagicRules.seconds(1234)).isEqualTo("1.2")
        assertThat(MagicRules.seconds(12_400)).isEqualTo("12")
    }
}
