package me.hektortm.wossystems.content

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class JsonTest {

    private fun obj(json: String): JsonObject = JsonParser.parseString(json).asJsonObject

    @Test
    fun missingAndNullAreBothAbsent() {
        val o = obj("{\"a\":null}")
        assertThat(Json.str(o, "a")).isNull()
        assertThat(Json.str(o, "b")).isNull()
        assertThat(Json.str(o, "a", "fallback")).isEqualTo("fallback")
        assertThat(Json.integer(o, "a", 7)).isEqualTo(7)
    }

    /** Every helper gives its default for a missing key and for an explicit JSON null alike. */
    @Test
    fun everyHelperTreatsMissingAndNullAsItsDefault() {
        val o = obj("{\"n\":null}")
        for (key in listOf("n", "missing")) {
            assertThat(Json.field(o, key)).`as`(key).isNull()
            assertThat(Json.str(o, key)).`as`(key).isNull()
            assertThat(Json.str(o, key, "fb")).`as`(key).isEqualTo("fb")
            assertThat(Json.str<String?>(o, key, null)).`as`(key).isNull()
            assertThat(Json.integer(o, key, 3)).`as`(key).isEqualTo(3)
            assertThat(Json.lng(o, key, 4L)).`as`(key).isEqualTo(4L)
            assertThat(Json.bool(o, key, true)).`as`(key).isTrue()
            assertThat(Json.strings(o, key)).`as`(key).isEmpty()
            assertThat(Json.array(o, key)).`as`(key).isEmpty()
            assertThat(Json.`object`(o, key).size()).`as`(key).isZero()
        }
    }

    @Test
    fun nonPrimitivesComeBackAsJsonText() {
        val o = obj("{\"data\":{\"material\":\"STONE\"},\"lore\":[\"a\",\"b\"]}")
        assertThat(Json.str(o, "data")).isEqualTo("{\"material\":\"STONE\"}")
        assertThat(Json.str(o, "lore")).isEqualTo("[\"a\",\"b\"]")
    }

    @Test
    fun booleansAcceptNumbers() {
        val o = obj("{\"t\":true,\"one\":1,\"zero\":0}")
        assertThat(Json.bool(o, "t", false)).isTrue()
        assertThat(Json.bool(o, "one", false)).isTrue()
        assertThat(Json.bool(o, "zero", true)).isFalse()
    }

    @Test
    fun stringsReadArraysAndArraysInsideStrings() {
        // A jsonb array, and a legacy text column that contains a JSON array.
        assertThat(Json.strings(obj("{\"x\":[\"a, with comma\",\"b\"]}"), "x")).containsExactly("a, with comma", "b")
        assertThat(Json.strings(obj("{\"x\":\"[\\\"a\\\",\\\"b\\\"]\"}"), "x")).containsExactly("a", "b")
        assertThat(Json.strings(obj("{\"x\":\"plain\"}"), "x")).containsExactly("plain")
        assertThat(Json.strings(obj("{}"), "x")).isEmpty()
    }
}
