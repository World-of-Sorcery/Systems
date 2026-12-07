package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.interactions.DisplayRules
import me.hektortm.wossystems.systems.interactions.DisplaySettings.Vec3
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.Test

class SpellVisualsTest {

    @Test
    fun growScalesOverTheLife() {
        assertThat(SpellVisuals.growScale("none", 0.3)).isEqualTo(1.0)
        assertThat(SpellVisuals.growScale("out", 0.0)).isZero()
        assertThat(SpellVisuals.growScale("out", 0.5)).isCloseTo(0.5, within(1e-9))
        assertThat(SpellVisuals.growScale("in", 1.0)).isZero()
        assertThat(SpellVisuals.growScale("in", 0.25)).isCloseTo(0.75, within(1e-9))
    }

    @Test
    fun billboardBytes() {
        assertThat(SpellVisuals.billboard("fixed")).isEqualTo(0.toByte())
        assertThat(SpellVisuals.billboard("vertical")).isEqualTo(1.toByte())
        assertThat(SpellVisuals.billboard("center")).isEqualTo(3.toByte())
    }

    @Test
    fun horizontalBillboard() {
        assertThat(SpellVisuals.billboard("horizontal")).isEqualTo(2.toByte())
    }

    @Test
    fun textStyleBytes() {
        assertThat(SpellVisuals.textFlags(false, false, false, "center")).isEqualTo(0.toByte())
        assertThat(SpellVisuals.textFlags(true, true, true, "left")).isEqualTo(0x0F.toByte())
        assertThat(SpellVisuals.textFlags(false, false, false, "right")).isEqualTo(0x10.toByte())
        assertThat(SpellVisuals.background("", 64)).isEqualTo(0x40000000) // Minecraft's default
        assertThat(SpellVisuals.background("#112233", 255)).isEqualTo(0xFF112233.toInt())
        assertThat(SpellVisuals.background("#112233", 0)).isEqualTo(0x00112233)
    }

    @Test
    fun brightnessIsWorldOrPacked() {
        assertThat(SpellVisuals.brightness("world", 15, 15)).isEqualTo(-1)
        assertThat(SpellVisuals.brightness("fixed", 15, 15)).isEqualTo(15 shl 4 or (15 shl 20))
        assertThat(SpellVisuals.brightness("fixed", 99, -3)).isEqualTo(15 shl 4)
    }

    @Test
    fun spinTurnsAfterTheTilt() {
        val none = Vec3(0.0, 0.0, 0.0)
        val tilted = look(Vec3(90.0, 0.0, 0.0), 0.0, 'y')
        assertThat(SpellVisuals.rotation(tilted, 1.0)).isEqualTo(DisplayRules.turn('x', 90.0))
        val spinning = look(none, 90.0, 'y')
        val q = SpellVisuals.rotation(spinning, 2.0) // 180° around y after 2 s
        assertThat(q.y).isCloseTo(1f, within(1e-6f))
        val both = look(Vec3(90.0, 0.0, 0.0), 90.0, 'z')
        val want = DisplayRules.multiply(DisplayRules.turn('z', 90.0), DisplayRules.turn('x', 90.0))
        assertThat(SpellVisuals.rotation(both, 1.0)).isEqualTo(want)
    }

    private fun look(tilt: Vec3, spin: Double, axis: Char): SpellVisuals.DisplayLook {
        val one = Vec3(1.0, 1.0, 1.0)
        return SpellVisuals.DisplayLook(
            "item", "minecraft:stone", "", "none", "", "", SpellVisuals.TextStyle.PLAIN, 1.0, one, tilt,
            Vec3(0.0, 0.0, 0.0), 0.0, spin, axis, "fixed", "none", false, "", -1, 1f, 0f, 1f, 3.0,
        )
    }

    @Test
    fun hexColours() {
        assertThat(SpellVisuals.rgb("#FF8000")).isEqualTo(0xFF8000)
        assertThat(SpellVisuals.rgb("wand")).isEqualTo(-1)
        assertThat(SpellVisuals.rgb("")).isEqualTo(-1)
    }
}
