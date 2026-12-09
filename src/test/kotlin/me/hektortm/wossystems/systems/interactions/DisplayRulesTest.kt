package me.hektortm.wossystems.systems.interactions

import me.hektortm.wossystems.systems.interactions.DisplayRules.Box
import me.hektortm.wossystems.systems.interactions.DisplayRules.Quat
import me.hektortm.wossystems.systems.interactions.DisplaySettings.Kind
import me.hektortm.wossystems.systems.interactions.DisplaySettings.Vec3
import me.hektortm.wossystems.systems.interactions.model.Interaction
import me.hektortm.wossystems.systems.interactions.model.InteractionDisplay
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/** Unit tests for [DisplaySettings] (reading the JSON) and [DisplayRules] (the maths). */
class DisplayRulesTest {

    private fun assertQuat(q: Quat, x: Double, y: Double, z: Double, w: Double) {
        assertThat(q.x.toDouble()).isCloseTo(x, within(EPS))
        assertThat(q.y.toDouble()).isCloseTo(y, within(EPS))
        assertThat(q.z.toDouble()).isCloseTo(z, within(EPS))
        assertThat(q.w.toDouble()).isCloseTo(w, within(EPS))
    }

    /** Where a rotation puts a point: q · v · q⁻¹. */
    private fun rotate(q: Quat, v: Vec3): Vec3 {
        val p = DisplayRules.multiply(DisplayRules.multiply(q, Quat(v.x.toFloat(), v.y.toFloat(), v.z.toFloat(), 0f)),
            Quat(-q.x, -q.y, -q.z, q.w))
        return Vec3(p.x.toDouble(), p.y.toDouble(), p.z.toDouble())
    }

    private fun assertVec(v: Vec3, x: Double, y: Double, z: Double) {
        assertThat(v.x).isCloseTo(x, within(EPS))
        assertThat(v.y).isCloseTo(y, within(EPS))
        assertThat(v.z).isCloseTo(z, within(EPS))
    }

    @Nested
    inner class Settings {

        @Test
        fun nothingStoredGivesTheDefaults() {
            for (json in arrayOf(null, "", "not json", "[]", "{}")) {
                val s = DisplaySettings.parse(json)
                assertThat(s.kind).isEqualTo(Kind.ITEM)
                assertThat(s.item).isEqualTo("minecraft:stone")
                assertThat(s.scale).isEqualTo(Vec3.ONE)
                assertThat(s.offset).isEqualTo(Vec3.ZERO)
                assertThat(s.brightness).isNull()
                assertThat(s.itemModel).isEmpty()
                assertThat(s.head).isEmpty()
                assertThat(s.viewRange).isEqualTo(1f)
                assertThat(s.animated()).isFalse()
                assertThat(s.touch.enabled()).isFalse()
            }
        }

        @Test
        fun readsEveryPart() {
            val s = DisplaySettings.parse("""
                    {"kind":"citem","citem":"wand","item_display":"ground","offset":[0,1.5,0],"yaw":90,"pitch":-10,
                     "transformation":{"translation":[0.1,0.2,0.3],"scale":[2,2,2],"left_rotation_deg":[0,45,0],"right_rotation_deg":[10,0,0]},
                     "billboard":"vertical","brightness":{"block":3,"sky":99},"glowing":true,"glow_color_override":16711680,
                     "view_range":2,"shadow_radius":0.5,"shadow_strength":0.8,"width":3,"height":4,
                     "animation":{"bob":{"enabled":true,"height":0.5,"period":2},"spin":{"enabled":true,"period":1.5,"axis":"Z","reverse":true}},
                     "touch":{"walk":true,"click":true,"width":1.5,"height":2}}
                    """)
            assertThat(s.kind).isEqualTo(Kind.CITEM)
            assertThat(s.citem).isEqualTo("wand")
            assertThat(s.itemDisplay).isEqualTo("ground")
            assertThat(s.offset).isEqualTo(Vec3(0.0, 1.5, 0.0))
            assertThat(s.yaw).isEqualTo(90f)
            assertThat(s.pitch).isEqualTo(-10f)
            assertThat(s.translation).isEqualTo(Vec3(0.1, 0.2, 0.3))
            assertThat(s.scale).isEqualTo(Vec3(2.0, 2.0, 2.0))
            assertThat(s.leftRotationDeg).isEqualTo(Vec3(0.0, 45.0, 0.0))
            assertThat(s.rightRotationDeg).isEqualTo(Vec3(10.0, 0.0, 0.0))
            assertThat(s.billboard).isEqualTo("vertical")
            assertThat(s.brightness).isEqualTo(DisplaySettings.Brightness(3, 15)) // 99 is cut to 15
            assertThat(s.glowing).isTrue()
            assertThat(s.glowColor).isEqualTo(0xFF0000)
            assertThat(s.bob).isEqualTo(DisplaySettings.Bob(true, 0.5, 40))
            assertThat(s.spin).isEqualTo(DisplaySettings.Spin(true, 30, 'z', true))
            assertThat(s.touch).isEqualTo(DisplaySettings.Touch(true, true, 1.5, 2.0))
            assertThat(s.animated()).isTrue()
        }

        @Test
        fun readsAnItemWithItsModelOrHead() {
            val model = DisplaySettings.parse("{\"kind\":\"item\",\"item\":\"PAPER\",\"item_model\":\"wand\"}")
            assertThat(model.item).isEqualTo("PAPER")
            assertThat(model.itemModel).isEqualTo("wand")

            val head = DisplaySettings.parse("{\"kind\":\"item\",\"item\":\"PLAYER_HEAD\",\"head\":\" {player_name} \"}")
            assertThat(head.head).isEqualTo("{player_name}")
        }

        @Test
        fun touchCanBeWalkingClickingOrBoth() {
            val walk = DisplaySettings.parse("{\"touch\":{\"walk\":true}}").touch
            val click = DisplaySettings.parse("{\"touch\":{\"click\":true}}").touch
            val old = DisplaySettings.parse("{\"touch\":{\"enabled\":true}}").touch
            val none = DisplaySettings.parse("{\"touch\":{\"width\":2}}").touch
            assertThat(walk).isEqualTo(DisplaySettings.Touch(true, false, 1.0, 1.0))
            assertThat(click).isEqualTo(DisplaySettings.Touch(false, true, 1.0, 1.0))
            assertThat(old).isEqualTo(walk) // how the first version stored "walk"
            assertThat(walk.enabled()).isTrue()
            assertThat(click.enabled()).isTrue()
            assertThat(none.enabled()).isFalse()
        }

        @Test
        fun wrongValuesFallBackInsteadOfFailing() {
            val s = DisplaySettings.parse("""
                    {"kind":"hologram","block":7,"offset":[1,2],"yaw":"north","transformation":"big","head":5,
                     "animation":{"bob":{"enabled":"yes","period":0},"spin":{"enabled":true,"period":0.01,"axis":"q"}},
                     "touch":{"enabled":true,"width":-3}}
                    """)
            assertThat(s.kind).isEqualTo(Kind.ITEM)
            assertThat(s.block).isEqualTo("minecraft:stone")
            assertThat(s.offset).isEqualTo(Vec3.ZERO)
            assertThat(s.yaw).isEqualTo(0f)
            assertThat(s.scale).isEqualTo(Vec3.ONE)
            assertThat(s.head).isEmpty()
            assertThat(s.bob.enabled).isFalse()
            // Never faster than half a second per turn.
            assertThat(s.spin).isEqualTo(DisplaySettings.Spin(true, 10, 'y', false))
            assertThat(s.touch.width).isEqualTo(0.0)
        }
    }

    @Nested
    inner class Rotation {

        @Test
        fun noDegreesIsNoRotation() {
            assertQuat(DisplayRules.fromDegrees(Vec3.ZERO), 0.0, 0.0, 0.0, 1.0)
        }

        @Test
        fun aQuarterTurnAroundEachAxis() {
            val h = Math.sqrt(0.5)
            assertQuat(DisplayRules.fromDegrees(Vec3(90.0, 0.0, 0.0)), h, 0.0, 0.0, h)
            assertQuat(DisplayRules.fromDegrees(Vec3(0.0, 90.0, 0.0)), 0.0, h, 0.0, h)
            assertQuat(DisplayRules.fromDegrees(Vec3(0.0, 0.0, 90.0)), 0.0, 0.0, h, h)
        }

        @Test
        fun xIsAppliedFirstThenYThenZ() {
            // Up (0,1,0): 90° around x lays it along z, 90° around y then turns that to x.
            assertVec(rotate(DisplayRules.fromDegrees(Vec3(90.0, 90.0, 0.0)), Vec3(0.0, 1.0, 0.0)), 1.0, 0.0, 0.0)
            // … and 90° around z then stands it up again.
            assertVec(rotate(DisplayRules.fromDegrees(Vec3(90.0, 90.0, 90.0)), Vec3(0.0, 1.0, 0.0)), 0.0, 1.0, 0.0)
        }
    }

    @Nested
    inner class Animation {

        private fun settings(animation: String): DisplaySettings =
            DisplaySettings.parse("{\"transformation\":{\"translation\":[1,2,3],\"left_rotation_deg\":[90,0,0]},\"animation\":$animation}")

        @Test
        fun aStillDisplayNeedsNoKeyframes() {
            val s = settings("{}")
            assertThat(DisplayRules.keyframeInterval(s)).isZero()
            val pose = DisplayRules.poseAt(s, 1234)
            assertThat(pose.translation).isEqualTo(Vec3(1.0, 2.0, 3.0))
            assertQuat(pose.leftRotation, Math.sqrt(0.5), 0.0, 0.0, Math.sqrt(0.5))
        }

        @Test
        fun bobMovesUpAndDownAroundTheRestingPlace() {
            val s = settings("{\"bob\":{\"enabled\":true,\"height\":0.5,\"period\":2}}") // 40 ticks
            assertVec(DisplayRules.poseAt(s, 0).translation, 1.0, 2.0, 3.0)
            assertVec(DisplayRules.poseAt(s, 10).translation, 1.0, 2.25, 3.0)
            assertVec(DisplayRules.poseAt(s, 20).translation, 1.0, 2.0, 3.0)
            assertVec(DisplayRules.poseAt(s, 30).translation, 1.0, 1.75, 3.0)
            assertVec(DisplayRules.poseAt(s, 40).translation, 1.0, 2.0, 3.0)
            // The rotation is left alone.
            assertQuat(DisplayRules.poseAt(s, 10).leftRotation, Math.sqrt(0.5), 0.0, 0.0, Math.sqrt(0.5))
        }

        @Test
        fun spinTurnsOnTopOfTheSetRotation() {
            val s = settings("{\"spin\":{\"enabled\":true,\"period\":2}}") // 40 ticks, around y
            // The set rotation lays "up" along z; a quarter turn around y then points it along x.
            assertVec(rotate(DisplayRules.poseAt(s, 0).leftRotation, Vec3(0.0, 1.0, 0.0)), 0.0, 0.0, 1.0)
            assertVec(rotate(DisplayRules.poseAt(s, 10).leftRotation, Vec3(0.0, 1.0, 0.0)), 1.0, 0.0, 0.0)
            assertVec(rotate(DisplayRules.poseAt(s, 50).leftRotation, Vec3(0.0, 1.0, 0.0)), 1.0, 0.0, 0.0)
            assertThat(DisplayRules.poseAt(s, 10).translation).isEqualTo(Vec3(1.0, 2.0, 3.0))

            val back = settings("{\"spin\":{\"enabled\":true,\"period\":2,\"reverse\":true}}")
            assertVec(rotate(DisplayRules.poseAt(back, 10).leftRotation, Vec3(0.0, 1.0, 0.0)), -1.0, 0.0, 0.0)
        }

        @Test
        fun bothRunAtTheirOwnSpeed() {
            val s = settings("{\"bob\":{\"enabled\":true,\"height\":1,\"period\":1},\"spin\":{\"enabled\":true,\"period\":4}}")
            val pose = DisplayRules.poseAt(s, 5) // a quarter of the bob, a sixteenth of the turn
            assertVec(pose.translation, 1.0, 2.5, 3.0)
            assertVec(rotate(pose.leftRotation, Vec3(0.0, 1.0, 0.0)), Math.sin(Math.toRadians(22.5)), 0.0, Math.cos(Math.toRadians(22.5)))
        }

        @Test
        fun keyframesAreFrequentEnoughAndEven() {
            assertThat(DisplayRules.keyframeInterval(settings("{\"spin\":{\"enabled\":true,\"period\":4}}"))).isEqualTo(10)
            assertThat(DisplayRules.keyframeInterval(settings("{\"spin\":{\"enabled\":true,\"period\":1}}"))).isEqualTo(4)
            assertThat(DisplayRules.keyframeInterval(settings("{\"spin\":{\"enabled\":true,\"period\":0.5}}"))).isEqualTo(2)
            assertThat(DisplayRules.keyframeInterval(settings("{\"bob\":{\"enabled\":true,\"period\":3}}"))).isEqualTo(6)
            assertThat(DisplayRules.keyframeInterval(settings("{\"bob\":{\"enabled\":true,\"period\":0.5}}"))).isEqualTo(2)
            // The faster of the two decides.
            assertThat(DisplayRules.keyframeInterval(settings(
                "{\"bob\":{\"enabled\":true,\"period\":10},\"spin\":{\"enabled\":true,\"period\":1}}"))).isEqualTo(4)
        }

        @Test
        fun aSpinNeverTurnsHalfwayBetweenTwoKeyframes() {
            for (period in doubleArrayOf(0.5, 0.7, 1.0, 1.3, 2.0, 4.0, 30.0)) {
                val s = settings("{\"spin\":{\"enabled\":true,\"period\":$period}}")
                val step = 360.0 * DisplayRules.keyframeInterval(s) / s.spin.periodTicks
                assertThat(step).`as`("period %s", period).isLessThanOrEqualTo(90.0)
            }
        }
    }

    @Nested
    inner class Touch {

        @Test
        fun anItemBoxIsCentredOnTheModel() {
            val s = DisplaySettings.parse(
                "{\"kind\":\"item\",\"transformation\":{\"translation\":[0,1,0]},\"touch\":{\"enabled\":true,\"width\":1,\"height\":2}}")
            assertThat(DisplayRules.touchBox(s, 10.0, 64.0, 10.0)).isEqualTo(Box(9.5, 64.0, 9.5, 10.5, 66.0, 10.5))
        }

        @Test
        fun aBlockBoxIsCentredOnTheBlockNotItsCorner() {
            val s = DisplaySettings.parse(
                "{\"kind\":\"block\",\"transformation\":{\"scale\":[2,2,2]},\"touch\":{\"enabled\":true,\"width\":2,\"height\":2}}")
            assertThat(DisplayRules.touchBox(s, 0.0, 0.0, 0.0)).isEqualTo(Box(0.0, 0.0, 0.0, 2.0, 2.0, 2.0))
        }

        @Test
        fun boxesOverlapOnlyWhenTheyShareSpace() {
            val box = Box(0.0, 0.0, 0.0, 1.0, 1.0, 1.0)
            assertThat(box.overlaps(Box(0.9, 0.9, 0.9, 2.0, 2.0, 2.0))).isTrue()
            assertThat(box.overlaps(Box(1.0, 0.0, 0.0, 2.0, 1.0, 1.0))).isFalse() // only touching
            assertThat(box.overlaps(Box(0.2, 1.5, 0.2, 0.8, 3.0, 0.8))).isFalse() // above
        }

        @Test
        fun aTouchDisplaySwitchesClickingTheBlockOff() {
            val plain = InteractionDisplay("orb", 1, "continue", "all", "{\"kind\":\"item\"}")
            val walk = InteractionDisplay("orb", 2, "continue", "all", "{\"touch\":{\"walk\":true}}")
            val click = InteractionDisplay("orb", 3, "continue", "all", "{\"touch\":{\"click\":true}}")
            assertThat(interaction().isTouchOnly).isFalse()
            assertThat(interaction(plain).isTouchOnly).isFalse()
            assertThat(interaction(plain, walk).isTouchOnly).isTrue()
            assertThat(interaction(plain, click).isTouchOnly).isTrue()
        }

        private fun interaction(vararg displays: InteractionDisplay): Interaction =
            Interaction("orb", listOf(), listOf(), listOf(*displays), listOf(), mutableListOf(), mutableListOf())

        @Test
        fun walkingInCountsOnceUntilThePlayerLeaves() {
            val inside = HashSet<String>()
            assertThat(DisplayRules.entered(inside, "a", false)).isFalse()
            assertThat(DisplayRules.entered(inside, "a", true)).isTrue()
            assertThat(DisplayRules.entered(inside, "a", true)).isFalse()
            assertThat(DisplayRules.entered(inside, "b", true)).isTrue() // another display counts on its own
            assertThat(DisplayRules.entered(inside, "a", false)).isFalse()
            assertThat(DisplayRules.entered(inside, "a", true)).isTrue()
        }
    }

    @Nested
    inner class ClientValues {

        @Test
        fun brightnessIsPackedAsTheClientReadsIt() {
            assertThat(DisplayRules.packBrightness(0, 0)).isZero()
            assertThat(DisplayRules.packBrightness(15, 15)).isEqualTo((15 shl 4) or (15 shl 20))
            assertThat(DisplayRules.packBrightness(5, 0)).isEqualTo(80)
        }

        @Test
        fun namesBecomeTheirIds() {
            assertThat(DisplayRules.billboard("fixed")).isEqualTo(0.toByte())
            assertThat(DisplayRules.billboard("Center")).isEqualTo(3.toByte())
            assertThat(DisplayRules.billboard("nonsense")).isEqualTo(0.toByte())
            assertThat(DisplayRules.itemDisplay("none")).isEqualTo(0.toByte())
            assertThat(DisplayRules.itemDisplay("ground")).isEqualTo(7.toByte())
            assertThat(DisplayRules.itemDisplay("FIXED")).isEqualTo(8.toByte())
            assertThat(DisplayRules.itemDisplay("nonsense")).isEqualTo(0.toByte())
        }
    }

    private companion object {
        const val EPS = 1e-5
    }

    // ── where displays stand and whether a line of sight hits their box ──────────

    @Test
    fun blockAnchorIsTheCentre() {
        assertThat(DisplayRules.anchor(false, 3.0, 64.0, -2.0)).isEqualTo(Vec3(3.5, 64.5, -1.5))
        assertThat(DisplayRules.anchor(false, 3.9, 64.2, -2.1)).isEqualTo(Vec3(3.5, 64.5, -2.5))
    }

    @Test
    fun npcAnchorIsItsFeet() {
        assertThat(DisplayRules.anchor(true, 3.2, 64.0, -2.7)).isEqualTo(Vec3(3.2, 64.0, -2.7))
    }

    private val ahead = Box(4.0, 0.0, 0.0, 5.0, 1.0, 1.0)

    @Test
    fun rayHitsBoxInFront() {
        assertThat(ahead.rayHit(Vec3(0.0, 0.5, 0.5), Vec3(1.0, 0.0, 0.0), 6.0)).isCloseTo(4.0, within(1e-9))
        assertThat(ahead.rayHit(Vec3(0.0, 0.5, 0.5), Vec3(2.0, 0.0, 0.0), 6.0)).isCloseTo(4.0, within(1e-9))
        assertThat(ahead.rayHit(Vec3(0.0, 0.5, 0.5), Vec3(1.0, 0.0, 0.0), 3.0)).isNull()
    }

    @Test
    fun rayMissesBoxBeside() {
        assertThat(ahead.rayHit(Vec3(0.0, 0.5, 0.5), Vec3(0.0, 0.0, 1.0), 6.0)).isNull()
        assertThat(ahead.rayHit(Vec3(0.0, 0.5, 0.5), Vec3(-1.0, 0.0, 0.0), 6.0)).isNull()
        assertThat(ahead.rayHit(Vec3(0.0, 0.5, 0.5), Vec3(0.0, 0.0, 0.0), 6.0)).isNull()
        assertThat(ahead.rayHit(Vec3(4.5, 0.5, 0.5), Vec3(1.0, 0.0, 0.0), 6.0)).isEqualTo(0.0)
    }
}
