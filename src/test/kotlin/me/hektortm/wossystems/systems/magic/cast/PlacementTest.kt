package me.hektortm.wossystems.systems.magic.cast

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.bukkit.util.Vector
import org.junit.jupiter.api.Test
import java.util.Random

/** The maths of Move, Random and Check (more-nodes spec §4.2). */
class PlacementTest {

    private val e = 1.0E-9

    @Test
    fun placeAtNamesAPart() {
        assertThat(Placement.bodyPart("target_feet")).isEqualTo("feet")
        assertThat(Placement.bodyPart("caster_head")).isEqualTo("head")
        assertThat(Placement.bodyPart("target_body")).isEqualTo("body")
        assertThat(Placement.bodyPart("point")).isEqualTo("body")
        assertThat(Placement.bodyPart("")).isEqualTo("body")
    }

    @Test
    fun offsetFlat() {
        // a tilted facing still moves forward along z; right of south is west
        val v = Placement.offset(Vector(0, 64, 0), Vector(0, -1, 1), 3.0, 2.0, 1.0)
        assertThat(v.x).isCloseTo(-1.0, within(e))
        assertThat(v.y).isCloseTo(66.0, within(e))
        assertThat(v.z).isCloseTo(3.0, within(e))
        // looking straight down: falls back to south instead of a zero vector
        val d = Placement.offset(Vector(0, 0, 0), Vector(0, -1, 0), 2.0, 0.0, 0.0)
        assertThat(d.z).isCloseTo(2.0, within(e))
    }

    @Test
    fun facingEveryMode() {
        val keep = Vector(1, 0, 0)
        val look = Vector(0, 0, 1)
        val point = Vector(0, 0, 0)
        val caster = Vector(0, 0, 10)
        val target = Vector(-5, 0, 0)
        val r = Random(1)
        assertThat(Placement.facing("keep", keep, look, point, caster, target, r)).isEqualTo(keep)
        assertThat(Placement.facing("caster_look", keep, look, point, caster, target, r)).isEqualTo(look)
        assertThat(Placement.facing("up", keep, look, point, caster, target, r)).isEqualTo(Vector(0, 1, 0))
        assertThat(Placement.facing("down", keep, look, point, caster, target, r)).isEqualTo(Vector(0, -1, 0))
        assertThat(Placement.facing("toward_caster", keep, look, point, caster, target, r)).isEqualTo(Vector(0, 0, 1))
        assertThat(Placement.facing("away_caster", keep, look, point, caster, target, r)).isEqualTo(Vector(0, 0, -1))
        assertThat(Placement.facing("toward_target", keep, look, point, caster, target, r)).isEqualTo(Vector(-1, 0, 0))
        assertThat(Placement.facing("toward_target", keep, look, point, caster, null, r)).isEqualTo(keep)
        assertThat(Placement.facing("random", keep, look, point, caster, target, r).length()).isCloseTo(1.0, within(e))
    }

    @Test
    fun pickDistinct() {
        val got = Placement.pick(3, 5, Random(7))
        assertThat(got).hasSize(3).doesNotHaveDuplicates()
        assertThat(got.all { it in 0 until 5 }).isTrue()
    }

    @Test
    fun pickMoreThanSize() {
        val got = Placement.pick(5, 2, Random(7))
        assertThat(got.sorted()).containsExactly(0, 1)
    }

    @Test
    fun compareBelowAbove() {
        assertThat(Placement.compare("below", 4.0, 5.0)).isTrue()
        assertThat(Placement.compare("below", 5.0, 5.0)).isFalse()
        assertThat(Placement.compare("above", 6.0, 5.0)).isTrue()
        assertThat(Placement.compare("above", 5.0, 5.0)).isFalse()
    }
}
