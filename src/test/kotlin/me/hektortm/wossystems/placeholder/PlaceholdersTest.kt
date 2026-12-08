package me.hektortm.wossystems.placeholder

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.function.Function

class PlaceholdersTest {

    @Test
    fun parsesTheThreeShapes() {
        assertThat(Placeholders.parse("server_name")).isEqualTo(Placeholders.Token("server_name", "server_name", null, null))
        assertThat(Placeholders.parse("player_cosmetic.prefix")).isEqualTo(Placeholders.Token("player_cosmetic.prefix", "player_cosmetic", "prefix", null))
        assertThat(Placeholders.parse("cooldowns.duration:daily-chest"))
            .isEqualTo(Placeholders.Token("cooldowns.duration:daily-chest", "cooldowns", "duration", "daily-chest"))
    }

    @Test
    fun rejectsWhatIsNotAToken() {
        assertThat(Placeholders.parse("")).isNull()
        assertThat(Placeholders.parse("\"text\":\"hi\"")).isNull()
        assertThat(Placeholders.parse("two words")).isNull()
    }

    @Test
    fun replacesKnownTokens() {
        assertThat(Placeholders.replace("&aHi {player_name}, kills: {stats.amount:kills}", LOOKUP)).isEqualTo("&aHi Hektor, kills: 12")
        assertThat(Placeholders.replace("[{empty}]", LOOKUP)).isEqualTo("[]")
    }

    @Test
    fun leavesUnknownTokensAsWritten() {
        assertThat(Placeholders.replace("{typo} and {stats.amount:deaths}", LOOKUP)).isEqualTo("{typo} and {stats.amount:deaths}")
    }

    @Test
    fun leavesJsonAlone() {
        val json = "tellraw @p {\"text\":\"{player_name}\",\"extra\":[{\"text\":\"!\"}]}"
        assertThat(Placeholders.replace(json, LOOKUP)).isEqualTo("tellraw @p {\"text\":\"Hektor\",\"extra\":[{\"text\":\"!\"}]}")
    }

    @Test
    fun handlesUnclosedAndEmptyInput() {
        assertThat(Placeholders.replace("{player_name", LOOKUP)).isEqualTo("{player_name")
        assertThat(Placeholders.replace("a { b {player_name}", LOOKUP)).isEqualTo("a { b Hektor")
        assertThat(Placeholders.replace("no tokens", LOOKUP)).isEqualTo("no tokens")
        assertThat(Placeholders.replace(null, LOOKUP)).isNull()
    }

    @Test
    fun splitsMultiLineValuesIntoLines() {
        assertThat(Placeholders.replaceLines(listOf("&6Wand", "{citems.lore:wand}", "{player_name}"), LOOKUP))
            .containsExactly("&6Wand", "&7A wand", "&7Of oak", "Hektor")
    }

    @Test
    fun glyphAndShiftTokens() {
        val glyph = Placeholders.parse("glyph:coin")!!
        assertThat(glyph.namespace).isEqualTo("glyph")
        assertThat(glyph.id).isEqualTo("coin")
        assertThat(glyph.isBare()).isFalse()
        assertThat(Placeholders.parse("shift:-8")!!.id).isEqualTo("-8")
        assertThat(Placeholders.parse("glyph:")).isNull()
    }

    @Test
    fun textTokens() {
        assertThat(Placeholders.parse("text:fontline_red:Quest Complete!"))
            .isEqualTo(Placeholders.Token("text:fontline_red:Quest Complete!", "text", "fontline_red", "Quest Complete!"))
        assertThat(Placeholders.parse("text:ft:")).isEqualTo(Placeholders.Token("text:ft:", "text", "ft", ""))
        assertThat(Placeholders.parse("text:ft")).isNull()
        assertThat(Placeholders.parse("text:Bad Sheet:x")).isNull()
        assertThat(Placeholders.replace("A {text:ft:Hi: you} B") { t -> if ("text" == t.namespace) "[" + t.key + "|" + t.id + "]" else null })
            .isEqualTo("A [ft|Hi: you] B")
    }

    @Test
    fun oldTokensUnchanged() {
        assertThat(Placeholders.parse("player_name")).isEqualTo(Placeholders.Token("player_name", "player_name", null, null))
        assertThat(Placeholders.parse("stats.amount:x")).isEqualTo(Placeholders.Token("stats.amount:x", "stats", "amount", "x"))
        assertThat(Placeholders.parse("citems.name:wos:x")).isEqualTo(Placeholders.Token("citems.name:wos:x", "citems", "name", "wos:x"))
        assertThat(Placeholders.parse("coin")).isEqualTo(Placeholders.Token("coin", "coin", null, null))
    }

    /** Every GUI render and hologram line goes through replace: a text without braces is handed back as it is. */
    @Test
    fun aTextWithoutBracesIsReturnedAsTheSameInstance() {
        val text = "&6Plain line"
        assertThat(Placeholders.replace(text, LOOKUP)).isSameAs(text)
        assertThat(Maths.fill(text)).isSameAs(text)
    }

    @Test
    fun jsonLeftAlone() {
        assertThat(Placeholders.replace("{\"text\":\"a\"}") { "X" }).isEqualTo("{\"text\":\"a\"}")
    }

    private companion object {
        val VALUES = mapOf(
            "player_name" to "Hektor",
            "stats.amount:kills" to "12",
            "citems.lore:wand" to "&7A wand\n&7Of oak",
            "empty" to "",
        )

        val LOOKUP: Function<Placeholders.Token, String?> = Function { token -> VALUES[token.raw] }
    }
}
