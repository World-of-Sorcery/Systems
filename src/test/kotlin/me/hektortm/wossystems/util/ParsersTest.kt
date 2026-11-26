package me.hektortm.wossystems.util

import me.hektortm.wossystems.text.ColorText
import me.hektortm.wossystems.text.SmallCaps
import me.hektortm.wossystems.text.TimeFormat
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Location
import org.bukkit.World
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * [Parsers] is only the old entry point the Java callers still use; each method hands over to
 * the class that owns the job (tested there). This pins that every one hands to the right place.
 */
class ParsersTest {

    @Test
    fun everyMethodHandsOverToItsOwner() {
        val world = mock(World::class.java)
        `when`(world.name).thenReturn("w")
        val loc = Location(world, 1.0, 2.0, 3.0)

        assertThat(Parsers.locationToString(loc)).isEqualTo(Locations.serialize(loc))
        assertThat(Parsers.stringToLocation("w,1,2")).isNull()
        assertThat(Parsers.parseUniStatic("ab")).isEqualTo(SmallCaps.convert("ab"))
        assertThat(Parsers.formatCooldownTime(61)).isEqualTo(TimeFormat.cooldown(61))
        assertThat(Parsers.parseColorFromString("Color:[argb0xFF102030]"))
            .isEqualTo(ColorText.bukkitColorArgb("Color:[argb0xFF102030]"))
        assertThat(Parsers.hexToBukkitColor("#102030")).isEqualTo(ColorText.bukkitColorHex("#102030"))
    }
}
