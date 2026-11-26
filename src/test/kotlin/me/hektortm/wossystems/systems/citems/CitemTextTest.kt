package me.hektortm.wossystems.systems.citems

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** A citem's name and lore lines: legacy & / § codes become real styles, none are left as text. */
class CitemTextTest {

    private fun anyObfuscated(c: Component): Boolean {
        if (c.decoration(TextDecoration.OBFUSCATED) == TextDecoration.State.TRUE) return true
        return c.children().any { anyObfuscated(it) }
    }

    @Test
    fun ampersandKIsObfuscated() {
        val c = CitemBuilder.parseText("&kSecret")
        assertThat(PlainTextComponentSerializer.plainText().serialize(c)).isEqualTo("Secret")
        assertThat(anyObfuscated(c)).isTrue()
    }

    @Test
    fun sectionKIsObfuscated() {
        val c = CitemBuilder.parseText("§c§kSecret")
        assertThat(PlainTextComponentSerializer.plainText().serialize(c)).isEqualTo("Secret")
        assertThat(anyObfuscated(c)).isTrue()
    }

    @Test
    fun anUnknownSectionCodeDoesNotBreakTheItem() {
        val c = CitemBuilder.parseText("§zOops §")
        assertThat(PlainTextComponentSerializer.plainText().serialize(c)).isEqualTo("zOops ")
    }

    @Test
    fun obfuscatedInTheCustomFont() {
        val c = CitemBuilder.text("&kSecret", true)
        assertThat(anyObfuscated(c)).isTrue()
    }
}
