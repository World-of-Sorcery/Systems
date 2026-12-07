package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.MagicAttributes
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.bukkit.Location
import org.bukkit.util.Vector
import org.junit.jupiter.api.Test
import java.util.Random

/** Change bolt, fragment directions and the Attribute rules (2026-11-03 spec §3, §5, §6). */
class BoltChangeTest {

    private fun bolt(speed: Double, redirect: Boolean): Bolt =
        Bolt(Location(null, 0.0, 64.0, 0.0), Vector(0.0, 0.0, speed), if (redirect) 1 else 0, 0)
            .flight(16.0, 0.4, 0, false, 0.0).redirectable(redirect)

    @Test
    fun speedIsSetThenMultipliedAndKeepsItsDirection() {
        val b = bolt(0.2, true)
        b.change(1.5, 1.0, null, null, "keep", 0.0, 0.0, 0, 0)
        assertThat(b.vel().length()).isCloseTo(1.5, within(1e-9))
        assertThat(b.vel().z).isCloseTo(1.5, within(1e-9))
        b.change(0.0, 2.0, null, null, "keep", 0.0, 0.0, 0, 0)
        assertThat(b.vel().length()).isCloseTo(3.0, within(1e-9))
        b.change(0.0, 10.0, null, null, "keep", 0.0, 0.0, 0, 0)
        assertThat(b.vel().length()).isCloseTo(Bolt.MAX_SPEED, within(1e-9))
        b.change(0.0, 0.001, null, null, "keep", 0.0, 0.0, 0, 0)
        assertThat(b.vel().length()).isCloseTo(Bolt.MIN_SPEED, within(1e-9))
    }

    @Test
    fun keepLeavesEverythingAsItWas() {
        val b = bolt(1.0, false)
        b.addTravelled(5.0)
        b.change(0.0, 1.0, null, null, "keep", 0.0, 0.0, 0, 0)
        assertThat(b.vel().length()).isCloseTo(1.0, within(1e-9))
        assertThat(b.travelled()).isEqualTo(5.0)
        assertThat(b.range()).isEqualTo(16.0)
        assertThat(b.size()).isEqualTo(0.4)
        assertThat(b.gravity()).isFalse()
        assertThat(b.acceleration()).isZero()
    }

    @Test
    fun rangeGravityAccelerationSizeAndPierceChange() {
        val b = bolt(1.0, false)
        b.addTravelled(10.0)
        b.change(0.0, 1.0, -0.05, true, "reset", 0.0, 1.2, 2, 0)
        assertThat(b.travelled()).isZero()
        assertThat(b.acceleration()).isEqualTo(-0.05)
        assertThat(b.gravity()).isTrue()
        assertThat(b.size()).isEqualTo(1.2)
        assertThat(b.pierce()).isEqualTo(2)
        b.change(0.0, 1.0, null, false, "extend", 8.0, 0.0, 0, 0)
        assertThat(b.range()).isEqualTo(24.0)
        assertThat(b.gravity()).isFalse()
    }

    @Test
    fun onlyRedirectBoltsGetMoreRedirects() {
        val steer = bolt(1.0, true)
        steer.change(0.0, 1.0, null, null, "keep", 0.0, 0.0, 0, 2)
        assertThat(steer.redirectsLeft()).isEqualTo(3)
        val plain = bolt(1.0, false)
        plain.change(0.0, 1.0, null, null, "keep", 0.0, 0.0, 0, 2)
        assertThat(plain.redirectsLeft()).isZero()
        steer.startReturn()
        steer.change(0.0, 1.0, null, null, "keep", 0.0, 0.0, 0, 2)
        assertThat(steer.redirectsLeft()).isZero()
    }

    @Test
    fun fragmentsFlyIntoTheirPattern() {
        val r = Random(7)
        val dome = Steering.burst(Vector(1, 0, 0), 200, "dome", 60.0, r)
        assertThat(dome).hasSize(200).allSatisfy { v ->
            assertThat(v.length()).isCloseTo(1.0, within(1e-9))
            assertThat(v.y).isGreaterThanOrEqualTo(-1e-9)
        }
        val cone = Steering.burst(Vector(0, 0, 2), 200, "cone", 60.0, r)
        assertThat(cone).allSatisfy { v -> assertThat(Math.toDegrees(v.angle(Vector(0, 0, 1)).toDouble())).isLessThanOrEqualTo(30 + 1e-6) }
        val sphere = Steering.burst(Vector(0, 1, 0), 400, "sphere", 60.0, r)
        assertThat(sphere.any { it.y < -0.5 }).isTrue()
        assertThat(sphere.any { it.y > 0.5 }).isTrue()
        assertThat(Steering.burst(Vector(0, 1, 0), 0, "dome", 60.0, r)).isEmpty()
    }

    @Test
    fun magicAttributesAreBonusesTheRestModifiers() {
        assertThat(EffectRules.magicBonus("max_mana", 50.0)).isEqualTo(MagicAttributes(50.0, 0.0, 0.0, 0.0))
        assertThat(EffectRules.magicBonus("mana_regen", 2.0)).isEqualTo(MagicAttributes(0.0, 2.0, 0.0, 0.0))
        assertThat(EffectRules.magicBonus("cooldown", 20.0)).isEqualTo(MagicAttributes(0.0, 0.0, 20.0, 0.0))
        assertThat(EffectRules.magicBonus("spell_damage", 15.0)).isEqualTo(MagicAttributes(0.0, 0.0, 0.0, 15.0))
        assertThat(EffectRules.magicBonus("scale", 50.0)).isNull()
        assertThat(EffectRules.modifierAmount("percent", -50.0)).isEqualTo(-0.5)
        assertThat(EffectRules.modifierAmount("add", 4.0)).isEqualTo(4.0)
    }

    @Test
    fun theSameSpellAndAttributeShareAKey() {
        assertThat(EffectRules.attributeKey("frog_curse", "scale")).isEqualTo(EffectRules.attributeKey("frog_curse", "scale"))
        assertThat(EffectRules.attributeKey("frog_curse", "scale")).isNotEqualTo(EffectRules.attributeKey("frog_curse", "movement_speed"))
        assertThat(EffectRules.attributeKey("frog_curse", "scale")).isNotEqualTo(EffectRules.attributeKey("other", "scale"))
        assertThat(EffectRules.attributeKey("Odd Id!", "scale")).matches("[a-z0-9._/-]+")
    }
}
