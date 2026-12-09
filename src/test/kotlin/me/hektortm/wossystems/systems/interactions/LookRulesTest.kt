package me.hektortm.wossystems.systems.interactions

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The rules of the is_looking_at condition, without a server. */
class LookRulesTest {

    @Test
    fun maxDistanceDefaults() {
        assertThat(LookRules.maxDistance(null)).isEqualTo(6.0)
        assertThat(LookRules.maxDistance("")).isEqualTo(6.0)
        assertThat(LookRules.maxDistance("  ")).isEqualTo(6.0)
        assertThat(LookRules.maxDistance("10")).isEqualTo(10.0)
        assertThat(LookRules.maxDistance(" 8 ")).isEqualTo(8.0)
        assertThat(LookRules.maxDistance("2.5")).isEqualTo(2.5)
        assertThat(LookRules.maxDistance("0")).isNull()
        assertThat(LookRules.maxDistance("-2")).isNull()
        assertThat(LookRules.maxDistance("far")).isNull()
        assertThat(LookRules.maxDistance("NaN")).isNull()
        assertThat(LookRules.maxDistance("Infinity")).isNull()
    }

    @Test
    fun parseNpcKey() {
        assertThat(LookRules.parseKey("npc:12")).isEqualTo(LookRules.Spot.Npc(12))
    }

    @Test
    fun parseBlockKey() {
        assertThat(LookRules.parseKey("block:world:10.0:64.0:-3.0")).isEqualTo(LookRules.Spot.Block("world", 10, 64, -3))
        assertThat(LookRules.parseKey("block:world_nether:-0.5:5.9:2")).isEqualTo(LookRules.Spot.Block("world_nether", -1, 5, 2))
    }

    @Test
    fun parseBadKey() {
        for (k in listOf(null, "", "npc:", "npc:x", "block:world:1:2", "block:world:a:2:3", "chest:1", "npc")) {
            assertThat(LookRules.parseKey(k)).describedAs(k ?: "null").isNull()
        }
    }

    @Test
    fun blockedByWall() {
        assertThat(LookRules.looking(5.0, 3.0)).isFalse()
    }

    @Test
    fun notBlocked() {
        assertThat(LookRules.looking(5.0, null)).isTrue()
        assertThat(LookRules.looking(5.0, 6.0)).isTrue()
        assertThat(LookRules.looking(5.0, 5.0)).isTrue()
        assertThat(LookRules.looking(null, null)).isFalse()
    }

    @Test
    fun usesLooking() {
        assertThat(LookRules.usesLooking(listOf("has_permission", "IS_LOOKING_AT"))).isTrue()
        assertThat(LookRules.usesLooking(listOf("is_not_looking_at"))).isTrue()
        assertThat(LookRules.usesLooking(listOf("has_permission", null))).isFalse()
    }

    // ── what the condition's value aims at ─────────────────────────────────────

    @Test
    fun bindingTargets() {
        for (v in listOf(null, "", "  ", "self", "SELF")) {
            assertThat(LookRules.parseTarget(v)).describedAs(v ?: "null").isEqualTo(LookRules.Target.Binding)
        }
    }

    @Test
    fun displayTargets() {
        assertThat(LookRules.parseTarget("display")).isEqualTo(LookRules.Target.AnyDisplay)
        assertThat(LookRules.parseTarget(" Display:7 ")).isEqualTo(LookRules.Target.Display(7))
        for (v in listOf("display:", "display:x", "block", "npc", "hologram:1")) {
            assertThat(LookRules.parseTarget(v)).describedAs(v).isNull()
        }
    }

    private val anchor = DisplaySettings.Vec3(10.5, 64.5, 10.5)
    private fun at(x: Double, y: Double, z: Double, w: Double = 1.0, h: Double = 1.0) =
        DisplaySettings.parse("""{"kind":"item","offset":[$x,$y,$z],"touch":{"width":$w,"height":$h}}""")

    @Test
    fun pickedDisplayOnly() {
        val displays = listOf(1 to at(0.0, 1.0, 0.0), 2 to at(2.0, 1.0, 0.0, w = 0.5, h = 2.0))
        val boxes = LookRules.displayBoxes(LookRules.Target.Display(2), displays, anchor)!!
        assertThat(boxes).containsExactly(DisplayRules.Box(12.25, 64.5, 10.25, 12.75, 66.5, 10.75))
    }

    @Test
    fun anyDisplayTakesAll() {
        val displays = listOf(1 to at(0.0, 1.0, 0.0), 2 to at(2.0, 1.0, 0.0))
        assertThat(LookRules.displayBoxes(LookRules.Target.AnyDisplay, displays, anchor)).hasSize(2)
        assertThat(LookRules.displayBoxes(LookRules.Target.AnyDisplay, emptyList(), anchor)).isEmpty()
    }

    @Test
    fun missingDisplayIsAnError() {
        assertThat(LookRules.displayBoxes(LookRules.Target.Display(9), listOf(1 to at(0.0, 0.0, 0.0)), anchor)).isNull()
    }
}
