package me.hektortm.wossystems.systems.resourcepack

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class SheetTextTest {

    @Test
    fun indexesOnlyCellsWithLetters() {
        assertThat(INDEX).containsOnlyKeys("ft", "ot", "band", "wide")
        assertThat(INDEX["ft"]!!.letters).hasSize(3)
        assertThat(INDEX["ft"]!!.overlap).isZero()
        assertThat(INDEX["band"]!!.overlap).isEqualTo(1)
        assertThat(INDEX["wide"]!!.overlap).isEqualTo(2)
    }

    @Test
    fun writesWithTheSheetAndKeepsTheRest() {
        // h has no cell of its own: the capital's; space and 2 stay as they are.
        assertThat(SheetText.write(INDEX["ft"], "Hi h 2!")).isEqualTo("\uE900\uE901 \uE900 2\uE902")
        assertThat(SheetText.write(INDEX["ot"], "A")).isEqualTo("\uE904")
    }

    @Test
    fun touchingLettersGetAMinusOneShiftBetweenTwoCells() {
        // -1 px (U+F801) between two cells only; the space is a cell of this sheet, "2" is not.
        assertThat(SheetText.write(INDEX["band"], "Hi hi")).isEqualTo("\uE910\uF801\uE911\uF801\uE912\uF801\uE910\uF801\uE911")
        assertThat(SheetText.write(INDEX["band"], "H2i")).isEqualTo("\uE9102\uE911")
    }

    @Test
    fun overlappingLettersGetAMinusTwoShiftBetweenTwoCells() {
        val minusTwo = Shift.of(-2)
        assertThat(minusTwo).isNotEmpty().isNotEqualTo(Shift.of(-1))
        assertThat(SheetText.write(INDEX["wide"], "HI H")).isEqualTo("\uE920" + minusTwo + "\uE921 \uE920")
    }

    @Test
    fun anUnknownSheetGivesNull() {
        assertThat(SheetText.write(INDEX["nope"], "Hi")).isNull()
    }

    private companion object {
        fun cell(id: String, cp: Int, sheet: String, letter: String?, overlap: Int): Glyph =
            Glyph(id, "icon", cp, 7, 6, 7, 0, 0, sheet, letter, overlap)

        val INDEX: Map<String, SheetText.Sheet> = SheetText.index(
            listOf(
                cell("ft_h", 0xE900, "ft", "H", 0),
                cell("ft_i", 0xE901, "ft", "I", 0),
                cell("ft_excl", 0xE902, "ft", "!", 0),
                cell("ft_4", 0xE903, "ft", null, 0),
                cell("ot_a", 0xE904, "ot", "a", 0),
                cell("band_h", 0xE910, "band", "H", 1),
                cell("band_i", 0xE911, "band", "I", 1),
                cell("band_space", 0xE912, "band", " ", 1),
                cell("wide_h", 0xE920, "wide", "H", 2),
                cell("wide_i", 0xE921, "wide", "I", 2),
                Glyph("coin", "icon", 0xE905, 9, 8, 9, 0),
            ),
        )
    }
}
