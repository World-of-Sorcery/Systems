package me.hektortm.wossystems.systems.magic.cast

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Location
import org.bukkit.util.Vector
import org.junit.jupiter.api.Test
import java.util.UUID

class BoltTest {

    private fun bolt(redirects: Int, bounces: Int) = Bolt(Location(null, 0.0, 64.0, 0.0), Vector(0, 0, 1), redirects, bounces)

    @Test
    fun returnResetsDistanceHitsAndRedirects() {
        val b = bolt(2, 0)
        b.addTravelled(16.0)
        b.hit().add(UUID.randomUUID())

        b.startReturn()

        assertThat(b.returning()).isTrue()
        assertThat(b.travelled()).isZero()
        assertThat(b.hit()).isEmpty()
        assertThat(b.canRedirect()).isFalse()
    }

    @Test
    fun bouncesCountDown() {
        val b = bolt(0, 2)
        assertThat(b.bounce()).isTrue()
        assertThat(b.bounce()).isTrue()
        assertThat(b.bounce()).isFalse()
    }
}
