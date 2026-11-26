package me.hektortm.wossystems.text

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The boxed font's glyph for a character, shared by the activity and the region boss bars. */
class LettersBgTest {

    @Test
    fun lettersOfBothCasesDigitsSpaceAndColonHaveABox() {
        assertThat(LettersBg.glyphOf('a')).isEqualTo(LettersBg.a)
        assertThat(LettersBg.glyphOf('Z')).isEqualTo(LettersBg.Z)
        assertThat(LettersBg.glyphOf('5')).isEqualTo(LettersBg.FIVE)
        assertThat(LettersBg.glyphOf(' ')).isEqualTo(LettersBg.SPACE)
        assertThat(LettersBg.glyphOf(':')).isEqualTo(LettersBg.COLON)
    }

    @Test
    fun otherCharactersHaveNone() {
        assertThat(LettersBg.glyphOf('é')).isNull()
        assertThat(LettersBg.glyphOf('|')).isNull()
        assertThat(LettersBg.glyphOf('!')).isNull()
        assertThat(LettersBg.glyphOf('٣')).isNull() // a digit, but not one the font has
    }
}
