package me.hektortm.wossystems.systems.magic.cast

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.util.Vector
import org.junit.jupiter.api.Test
import java.util.UUID

class BarriersTest {

    private val me = UUID.randomUUID()
    private val other = UUID.randomUUID()

    @Test
    fun stopsOtherCastersBoltsInside() {
        val barriers = Barriers()
        barriers.add(null, me) { p -> p.x < 10 }

        assertThat(barriers.stops(null, other, Vector(5, 64, 0))).isTrue()
        assertThat(barriers.stops(null, other, Vector(20, 64, 0))).isFalse()
    }

    @Test
    fun ownBoltsPass() {
        val barriers = Barriers()
        barriers.add(null, me) { true }
        assertThat(barriers.stops(null, me, Vector(0, 64, 0))).isFalse()
    }

    @Test
    fun removedBarrierLetsThrough() {
        val barriers = Barriers()
        val b = barriers.add(null, me) { true }
        b.remove()
        assertThat(barriers.stops(null, other, Vector(0, 64, 0))).isFalse()
    }
}
