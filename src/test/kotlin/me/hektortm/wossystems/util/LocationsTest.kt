package me.hektortm.wossystems.util

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.World
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.`when`

/**
 * [Locations] (de)serialises [Location]s to the `world,x,y,z[,yaw,pitch]` strings stored in
 * `inter_blocks`/`placed_citems`. The round-trip is load-bearing: the same string form is what
 * the T12 Postgres migration transforms, so a regression here silently corrupts data.
 */
class LocationsTest {

    @Test
    fun locationRoundTripPreservesAllComponents() {
        val world = mock(World::class.java)
        `when`(world.name).thenReturn("world")

        val loc = Location(world, 10.5, 64.0, -20.25, 90.0f, -45.0f)
        val serialized = Locations.serialize(loc)
        assertThat(serialized).isEqualTo("world,10.5,64.0,-20.25,90.0,-45.0")

        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<World?> { Bukkit.getWorld("world") }.thenReturn(world)

            val parsed = Locations.parse(serialized)
            assertThat(parsed).isNotNull()
            assertThat(parsed!!.world).isSameAs(world)
            assertThat(parsed.x).isEqualTo(10.5)
            assertThat(parsed.y).isEqualTo(64.0)
            assertThat(parsed.z).isEqualTo(-20.25)
            assertThat(parsed.yaw).isEqualTo(90.0f)
            assertThat(parsed.pitch).isEqualTo(-45.0f)
        }
    }

    @Test
    fun locationCodecHandlesOddWorldNamesAndNegativeCoords() {
        val world = mock(World::class.java)
        `when`(world.name).thenReturn("world_the_end-1")

        val loc = Location(world, -0.5, 5.0, -4096.75)
        val serialized = Locations.serialize(loc)
        // No yaw/pitch set → default 0.0
        assertThat(serialized).isEqualTo("world_the_end-1,-0.5,5.0,-4096.75,0.0,0.0")

        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<World?> { Bukkit.getWorld("world_the_end-1") }.thenReturn(world)
            val parsed = Locations.parse(serialized)
            assertThat(parsed).isNotNull()
            assertThat(parsed!!.x).isEqualTo(-0.5)
            assertThat(parsed.z).isEqualTo(-4096.75)
        }
    }

    @Test
    fun stringToLocationDefaultsYawAndPitchWhenOmitted() {
        val world = mock(World::class.java)
        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<World?> { Bukkit.getWorld("world") }.thenReturn(world)

            val parsed = Locations.parse("world,1.0,2.0,3.0")
            assertThat(parsed).isNotNull()
            assertThat(parsed!!.yaw).isEqualTo(0.0f)
            assertThat(parsed.pitch).isEqualTo(0.0f)
        }
    }

    @Test
    fun stringToLocationReturnsNullForUnloadedWorld() {
        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<World?> { Bukkit.getWorld("ghost") }.thenReturn(null)
            assertThat(Locations.parse("ghost,1.0,2.0,3.0")).isNull()
        }
    }

    @Test
    fun stringToLocationReturnsNullForMalformedInput() {
        // Null, fewer than 4 parts, and a non-numeric coordinate: all give null.
        assertThat(Locations.parse(null)).isNull()
        assertThat(Locations.parse("world,1.0,2.0")).isNull()
        assertThat(Locations.parse("world,x,2.0,3.0")).isNull()
    }
}
