package me.hektortm.wossystems.systems.guis

import me.hektortm.wossystems.systems.guis.model.BackgroundRule
import me.hektortm.wossystems.systems.resourcepack.Glyph
import me.hektortm.wossystems.systems.resourcepack.Shift
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GuiBackgroundTest {

    private fun background(rows: Int): Glyph = Glyph("bg", "background", 0xE900, 222, 13, 176, rows)

    private fun rule(id: Int, glyph: String): BackgroundRule = BackgroundRule(id, glyph, "all", listOf())

    @Test
    fun titlePrefixFor176() {
        assertEquals("&f\uF804" + "\uE900" + "\uF808\uF806\uF804\uF801&r", GuiBackground.titlePrefix(background(6)))
    }

    private fun prefix(width: Int, offsetX: Int): String? =
        GuiBackground.titlePrefix(Glyph("bg", "background", 0xE900, 222, 13, width, 6, offsetX))

    @Test
    fun titlePrefixFor176IsUnchanged() {
        assertEquals("&f" + Shift.of(-8) + "\uE900" + Shift.of(-169) + "&r", prefix(176, 0))
        assertEquals(prefix(176, 0), GuiBackground.titlePrefix(background(6)))
    }

    @Test
    fun titlePrefixCentresAWiderPicture() {
        // W = 256: shift1 = -8 - 40 = -48, shift2 = -(-48 + 257) = -209
        assertEquals("&f" + Shift.of(-48) + "\uE900" + Shift.of(-209) + "&r", prefix(256, 0))
    }

    @Test
    fun titlePrefixAppliesTheOffset() {
        // W = 200, +5: shift1 = -8 - 12 + 5 = -15, shift2 = -(-15 + 201) = -186
        assertEquals("&f" + Shift.of(-15) + "\uE900" + Shift.of(-186) + "&r", prefix(200, 5))
    }

    @Test
    fun titlePrefixRoundsDownForANarrowOddPicture() {
        // W = 175: floor(-1 / 2) = -1, shift1 = -8 + 1 = -7, shift2 = -(-7 + 176) = -169
        assertEquals("&f" + Shift.of(-7) + "\uE900" + Shift.of(-169) + "&r", prefix(175, 0))
    }

    @Test
    fun titlePrefixIsNullWhenAShiftIsOutOfRange() {
        // offset +2000: shift1 = -8 + 2000 = 1992, above the 1023 the shift font can draw
        assertNull(prefix(176, 2000))
        // W = 3000: shift1 = -8 - 1412 = -1420
        assertNull(prefix(3000, 0))
    }

    @Test
    fun titlePrefixIsNullForAGlyphWithoutACodepoint() {
        assertNull(GuiBackground.titlePrefix(Glyph("bg", "background", 0, 222, 13, 176, 6)))
        assertNull(GuiBackground.titlePrefix(Glyph("bg", "background", -5, 222, 13, 176, 6)))
    }

    @Test
    fun aGlyphWithoutACodepointDoesNotFit() {
        assertFalse(GuiBackground.fits(Glyph("bg", "background", 0, 222, 13, 176, 6), 6))
        assertFalse(GuiBackground.fits(Glyph("bg", "background", -1, 222, 13, 176, 0), 6))
    }

    @Test
    fun chooseOverrideWins() {
        assertEquals("o", GuiBackground.choose("o", listOf(rule(1, "r")), { true }, "own"))
    }

    @Test
    fun chooseFirstPassingRule() {
        val rules = listOf(rule(1, "a"), rule(2, "b"), rule(3, "c"))
        assertEquals("b", GuiBackground.choose(null, rules, { r -> r.id >= 2 }, "own"))
    }

    @Test
    fun chooseFallsBackToOwn() {
        assertEquals("own", GuiBackground.choose(null, listOf(rule(1, "a")), { false }, "own"))
    }

    @Test
    fun chooseNoneIsNull() {
        assertNull(GuiBackground.choose(null, listOf(), { true }, null))
    }

    @Test
    fun refusesBackgroundWithOtherRows() {
        assertTrue(GuiBackground.fits(background(6), 6))
        assertFalse(GuiBackground.fits(background(6), 3))
        assertFalse(GuiBackground.fits(Glyph("i", "icon", 0xE901, 9, 8, 9, 6), 6))
        assertFalse(GuiBackground.fits(null, 6))
        assertTrue(GuiBackground.fits(background(0), 3), "rows 0 = made for any size")
        assertTrue(GuiBackground.fits(background(0), 6))
        assertFalse(GuiBackground.fits(Glyph("i", "icon", 0xE901, 9, 8, 9, 0), 3))
    }

    @Test
    fun titleWithDrawsAFittingBackgroundInFrontOfTheTitle() {
        val title: Component = Component.text("Spellbook")
        val plain = PlainTextComponentSerializer.plainText().serialize(GuiBackground.titleWith(background(6), 6, title))
        val prefix = GuiBackground.titlePrefix(background(6))!!.replace("&f", "").replace("&r", "")
        assertEquals(prefix + "Spellbook", plain)
        assertEquals(prefix + "Spellbook", PlainTextComponentSerializer.plainText().serialize(GuiBackground.titleWith(background(0), 6, title)))
    }

    @Test
    fun titleWithLeavesTheTitleAloneWhenTheGlyphDoesNotFit() {
        val title: Component = Component.text("Spellbook")
        assertSame(title, GuiBackground.titleWith(null, 6, title))
        assertSame(title, GuiBackground.titleWith(background(3), 6, title))
        assertSame(title, GuiBackground.titleWith(Glyph("i", "icon", 0xE901, 9, 8, 9, 0), 6, title))
    }
}
