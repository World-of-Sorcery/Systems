package me.hektortm.wossystems.text

import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Color
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ColorTextTest {

    @Test
    fun everyHexFormBecomesTheSameLegacyCode() {
        val want = "§x§f§f§0§0§a§aHi"
        assertEquals(want, ColorText.legacy("&#ff00aaHi"))
        assertEquals(want, ColorText.legacy("#ff00aaHi"))
        assertEquals(want, ColorText.legacy("<#ff00aa>Hi"))
    }

    @Test
    fun ampersandAndSectionCodesBothWork() {
        assertEquals("§6a§lb", ColorText.legacy("&6a§lb"))
    }

    @Test
    fun componentCarriesTheHexColour() {
        val c = ColorText.component("&#12ab34Fire")
        assertEquals("Fire", PlainTextComponentSerializer.plainText().serialize(c))
        val coloured = if (c.children().isEmpty()) c else c.children()[0]
        assertEquals(TextColor.fromHexString("#12ab34"), coloured.color())
    }

    /** Holograms and displays run every line through [ColorText.hex] each pass. */
    @Test
    fun hexReturnsATextWithoutHashSignUntouched() {
        val text = "&6Plain &lline"
        assertThat(ColorText.hex(text)).isSameAs(text)
    }

    // ---- Bukkit colours ------------------------------------------------------------------

    @Test
    fun parseColorFromStringParsesArgbHex() {
        val c = ColorText.bukkitColorArgb("Color:[argb0xFFFCBA03]")!!
        assertThat(c.red).isEqualTo(252)
        assertThat(c.green).isEqualTo(186)
        assertThat(c.blue).isEqualTo(3)
    }

    @Test
    fun parseColorFromStringHandlesNullEmptyAndGarbage() {
        assertThat(ColorText.bukkitColorArgb(null)).isNull()
        assertThat(ColorText.bukkitColorArgb("")).isNull()
        // Unrecognised format falls through to the WHITE fallback.
        assertThat(ColorText.bukkitColorArgb("not a color")).isEqualTo(Color.WHITE)
        // A bad number inside the right frame too.
        assertThat(ColorText.bukkitColorArgb("Color:[argb0xZZ]")).isEqualTo(Color.WHITE)
    }

    @Test
    fun hexToBukkitColorAcceptsWithAndWithoutHash() {
        val withHash = ColorText.bukkitColorHex("#FF8800")!!
        val without = ColorText.bukkitColorHex("FF8800")
        assertThat(withHash.red).isEqualTo(255)
        assertThat(withHash.green).isEqualTo(136)
        assertThat(withHash.blue).isEqualTo(0)
        assertThat(without).isEqualTo(withHash)
    }

    @Test
    fun hexToBukkitColorRejectsWrongLengthAndBadHex() {
        assertThat(ColorText.bukkitColorHex("FFF")).isNull()
        assertThat(ColorText.bukkitColorHex("GGGGGG")).isNull()
    }
}
