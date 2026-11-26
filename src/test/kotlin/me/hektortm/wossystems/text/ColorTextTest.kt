package me.hektortm.wossystems.text

import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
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
}
