package me.hektortm.wossystems.util

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.World
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.`when`

/**
 * Unit tests for [Parsers] — the codec that (de)serialises [Location]s to the
 * `world,x,y,z[,yaw,pitch]` strings stored in `inter_blocks`/`placed_citems`,
 * plus the pure colour/duration/text helpers. The location round-trip is load-bearing: the
 * same string form is what the T12 Postgres migration transforms, so a regression here is a
 * silent data-corruption class.
 */
class ParsersTest {

    // ---- location codec ------------------------------------------------------------------

    @Test
    fun locationRoundTripPreservesAllComponents() {
        val world = mock(World::class.java)
        `when`(world.name).thenReturn("world")

        val loc = Location(world, 10.5, 64.0, -20.25, 90.0f, -45.0f)
        val serialized = Parsers.locationToString(loc)
        assertThat(serialized).isEqualTo("world,10.5,64.0,-20.25,90.0,-45.0")

        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<World?> { Bukkit.getWorld("world") }.thenReturn(world)

            val parsed = Parsers.stringToLocation(serialized)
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
        val serialized = Parsers.locationToString(loc)
        // No yaw/pitch set → default 0.0
        assertThat(serialized).isEqualTo("world_the_end-1,-0.5,5.0,-4096.75,0.0,0.0")

        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<World?> { Bukkit.getWorld("world_the_end-1") }.thenReturn(world)
            val parsed = Parsers.stringToLocation(serialized)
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

            val parsed = Parsers.stringToLocation("world,1.0,2.0,3.0")
            assertThat(parsed).isNotNull()
            assertThat(parsed!!.yaw).isEqualTo(0.0f)
            assertThat(parsed.pitch).isEqualTo(0.0f)
        }
    }

    @Test
    fun stringToLocationReturnsNullForUnloadedWorld() {
        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<World?> { Bukkit.getWorld("ghost") }.thenReturn(null)
            assertThat(Parsers.stringToLocation("ghost,1.0,2.0,3.0")).isNull()
        }
    }

    @Test
    fun stringToLocationReturnsNullForMalformedInput() {
        // Fewer than 4 parts, and a non-numeric coordinate: both are caught → null.
        assertThat(Parsers.stringToLocation("world,1.0,2.0")).isNull()
        assertThat(Parsers.stringToLocation("world,x,2.0,3.0")).isNull()
    }

    // ---- cooldown formatting -------------------------------------------------------------

    @Test
    fun formatCooldownTimeChoosesTheRightGranularity() {
        assertThat(Parsers.formatCooldownTime(0)).isEqualTo("00")
        assertThat(Parsers.formatCooldownTime(59)).isEqualTo("59")
        assertThat(Parsers.formatCooldownTime(60)).isEqualTo("01:00")
        assertThat(Parsers.formatCooldownTime(3599)).isEqualTo("59:59")
        assertThat(Parsers.formatCooldownTime(3600)).isEqualTo("01:00:00")
        assertThat(Parsers.formatCooldownTime(86400)).isEqualTo("1d 00:00:00")
        assertThat(Parsers.formatCooldownTime(90061)).isEqualTo("1d 01:01:01")
    }

    // ---- colour parsing ------------------------------------------------------------------

    @Test
    fun parseColorFromStringParsesArgbHex() {
        val c = Parsers.parseColorFromString("Color:[argb0xFFFCBA03]")!!
        assertThat(c.red).isEqualTo(252)
        assertThat(c.green).isEqualTo(186)
        assertThat(c.blue).isEqualTo(3)
    }

    @Test
    fun parseColorFromStringHandlesNullEmptyAndGarbage() {
        assertThat(Parsers.parseColorFromString(null)).isNull()
        assertThat(Parsers.parseColorFromString("")).isNull()
        // Unrecognised format falls through to the WHITE fallback.
        assertThat(Parsers.parseColorFromString("not a color")).isEqualTo(Color.WHITE)
    }

    @Test
    fun hexToBukkitColorAcceptsWithAndWithoutHash() {
        val withHash = Parsers.hexToBukkitColor("#FF8800")!!
        val without = Parsers.hexToBukkitColor("FF8800")
        assertThat(withHash.red).isEqualTo(255)
        assertThat(withHash.green).isEqualTo(136)
        assertThat(withHash.blue).isEqualTo(0)
        assertThat(without).isEqualTo(withHash)
    }

    @Test
    fun hexToBukkitColorRejectsWrongLengthAndBadHex() {
        assertThat(Parsers.hexToBukkitColor("FFF")).isNull()
        assertThat(Parsers.hexToBukkitColor("GGGGGG")).isNull()
    }

    // ---- stylised text -------------------------------------------------------------------

    @Test
    fun parseUniStaticMapsKnownCharsAndPassesThroughUnknown() {
        assertThat(Parsers.parseUniStatic("abc")).isEqualTo("ᴀʙᴄ")
        assertThat(Parsers.parseUniStatic("A")).isEqualTo("ᴀ")
        // A digit is remapped to a stylised glyph...
        assertThat(Parsers.parseUniStatic("5")).isNotEqualTo("5")
        // ...but a character absent from the table is left untouched.
        assertThat(Parsers.parseUniStatic("é")).isEqualTo("é")
    }

    /**
     * Pins the table entries around the `$` literal in `NORMAL_CHARS` /
     * `STYLIZED_CHARS`: a `$` read as a string template would shift or drop them.
     */
    @Test
    fun parseUniStaticKeepsSymbolsAroundTheDollarSign() {
        assertThat(Parsers.parseUniStatic("!@#\$%^&*")).isEqualTo("!@#\$%^&*")
        assertThat(Parsers.parseUniStatic("\$a\$")).isEqualTo("\$ᴀ\$")
        assertThat(Parsers.parseUniStatic("0 9~")).isEqualTo("𝟘 𝟡~")
    }
}
