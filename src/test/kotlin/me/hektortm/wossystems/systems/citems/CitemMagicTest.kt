package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.systems.magic.MagicAttributes
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The citem data's wand flag and magic component (magic spec §6.2, §6.3), as CitemBuilder keeps them on the item. */
class CitemMagicTest {

    @Test
    fun theWandFlag() {
        assertThat(CitemRules.isWand(data("{\"wand\":true}"))).isTrue()
        assertThat(CitemRules.isWand(data("{\"wand\":false}"))).isFalse()
        assertThat(CitemRules.isWand(data("{\"wand\":\"yes\"}"))).isFalse()
        assertThat(CitemRules.isWand(data("{}"))).isFalse()
    }

    @Test
    fun theMagicComponentIsKeptAsJson() {
        val json = CitemRules.magicComponent(data("{\"magic\":{\"slot\":\"armor\",\"max_mana\":30}}"))
        assertThat(MagicAttributes.parse(json, "armor")).isEqualTo(MagicAttributes(30.0, 0.0, 0.0, 0.0))
        assertThat(CitemRules.magicComponent(data("{\"magic\":null}"))).isNull()
        assertThat(CitemRules.magicComponent(data("{\"magic\":[]}"))).isNull()
        assertThat(CitemRules.magicComponent(data("{}"))).isNull()
    }

    companion object {
        @JvmStatic
        fun data(json: String): JsonObject = JsonParser.parseString(json).asJsonObject
    }
}
