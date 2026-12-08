package me.hektortm.wossystems.systems.resourcepack

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class GlyphDAOTest {

    private fun json(s: String): JsonObject = JsonParser.parseString(s).asJsonObject

    @Test
    fun mapsAGlyph() {
        val g = GlyphDAO.map(json("{\"id\":\"bg\",\"kind\":\"background\",\"codepoint\":59648,\"width\":176,\"rows\":6,\"offset_x\":3}"))
        assertThat(g.character()).isEqualTo("\uE900")
        assertThat(g.offsetX).isEqualTo(3)
        assertThat(g.sheet).isNull()
        assertThat(g.letter).isNull()
    }

    @Test
    fun mapsASheetCell() {
        val g = GlyphDAO.map(json("{\"id\":\"ft_a\",\"kind\":\"icon\",\"codepoint\":59648,\"sheet\":\"ft\",\"letter\":\"A\",\"letters_touch\":true}"))
        assertThat(g.sheet).isEqualTo("ft")
        assertThat(g.letter).isEqualTo("A")
        assertThat(g.lettersOverlap).isEqualTo(1)
    }

    @Test
    fun readsTheLetterOverlapBeforeTheOldTouchFlag() {
        assertThat(GlyphDAO.map(json("{\"id\":\"ft_a\",\"codepoint\":59648,\"sheet\":\"ft\",\"letters_overlap\":2,\"letters_touch\":true}")).lettersOverlap).isEqualTo(2)
        assertThat(GlyphDAO.map(json("{\"id\":\"ft_a\",\"codepoint\":59648,\"sheet\":\"ft\"}")).lettersOverlap).isZero()
    }

    @Test
    fun aGlyphWithoutAUsableCodepointIsRefused() {
        assertThatThrownBy { GlyphDAO.map(json("{\"id\":\"a\"}")) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { GlyphDAO.map(json("{\"id\":\"a\",\"codepoint\":-3}")) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { GlyphDAO.map(json("{\"id\":\"a\",\"codepoint\":1114112}")) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
