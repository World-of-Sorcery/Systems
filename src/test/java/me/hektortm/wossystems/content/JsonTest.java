package me.hektortm.wossystems.content;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JsonTest {
    private static JsonObject obj(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    @Test
    void missingAndNullAreBothAbsent() {
        JsonObject o = obj("{\"a\":null}");
        assertThat(Json.str(o, "a")).isNull();
        assertThat(Json.str(o, "b")).isNull();
        assertThat(Json.str(o, "a", "fallback")).isEqualTo("fallback");
        assertThat(Json.integer(o, "a", 7)).isEqualTo(7);
    }

    /** Every helper gives its default for a missing key and for an explicit JSON null alike. */
    @Test
    void everyHelperTreatsMissingAndNullAsItsDefault() {
        JsonObject o = obj("{\"n\":null}");
        for (String key : new String[]{"n", "missing"}) {
            assertThat(Json.field(o, key)).as(key).isNull();
            assertThat(Json.str(o, key)).as(key).isNull();
            assertThat(Json.str(o, key, "fb")).as(key).isEqualTo("fb");
            String noFallback = null;
            assertThat(Json.str(o, key, noFallback)).as(key).isNull();
            assertThat(Json.integer(o, key, 3)).as(key).isEqualTo(3);
            assertThat(Json.lng(o, key, 4L)).as(key).isEqualTo(4L);
            assertThat(Json.bool(o, key, true)).as(key).isTrue();
            assertThat(Json.strings(o, key)).as(key).isEmpty();
            assertThat(Json.array(o, key)).as(key).isEmpty();
            assertThat(Json.object(o, key).size()).as(key).isZero();
        }
    }

    @Test
    void nonPrimitivesComeBackAsJsonText() {
        JsonObject o = obj("{\"data\":{\"material\":\"STONE\"},\"lore\":[\"a\",\"b\"]}");
        assertThat(Json.str(o, "data")).isEqualTo("{\"material\":\"STONE\"}");
        assertThat(Json.str(o, "lore")).isEqualTo("[\"a\",\"b\"]");
    }

    @Test
    void booleansAcceptNumbers() {
        JsonObject o = obj("{\"t\":true,\"one\":1,\"zero\":0}");
        assertThat(Json.bool(o, "t", false)).isTrue();
        assertThat(Json.bool(o, "one", false)).isTrue();
        assertThat(Json.bool(o, "zero", true)).isFalse();
    }

    @Test
    void stringsReadArraysAndArraysInsideStrings() {
        // A jsonb array, and a legacy text column that contains a JSON array.
        assertThat(Json.strings(obj("{\"x\":[\"a, with comma\",\"b\"]}"), "x")).containsExactly("a, with comma", "b");
        assertThat(Json.strings(obj("{\"x\":\"[\\\"a\\\",\\\"b\\\"]\"}"), "x")).containsExactly("a", "b");
        assertThat(Json.strings(obj("{\"x\":\"plain\"}"), "x")).containsExactly("plain");
        assertThat(Json.strings(obj("{}"), "x")).isEmpty();
    }
}
