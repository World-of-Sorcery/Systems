package me.hektortm.wossystems.systems.tablist

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class NametagsTest {

    private fun plain(c: Component): String = PlainTextComponentSerializer.plainText().serialize(c)

    @Test
    fun teamNamesSortLikeTheNames() {
        assertThat(Nametags.teamName("HektorTM")).isEqualTo("wos_hektortm")
        assertThat(Nametags.teamName("alice").compareTo(Nametags.teamName("Bob"))).isNegative()
    }

    @Test
    fun noPrefixIsAPlainWhiteName() {
        assertThat(Nametags.tagOf("", "Steve")).isEqualTo(Nametags.Tag.PLAIN)
        assertThat(Nametags.tagOf(null, "Steve")).isEqualTo(Nametags.Tag.PLAIN)
    }

    @Test
    fun thePrefixIsFollowedByASpaceAndTheNameTakesItsLastColour() {
        val tag = Nametags.tagOf("&8[&cDirector&8] &c", "HektorTM")
        assertThat(plain(tag.prefix)).isEqualTo("[Director]  ")
        assertThat(tag.color).isEqualTo(NamedTextColor.RED)
    }

    @Test
    fun aNameAfterAPrefixWithoutColourAtTheEndHasThePrefixColour() {
        assertThat(Nametags.tagOf("&6Wizard", "Steve").color).isEqualTo(NamedTextColor.GOLD)
    }

    @Test
    fun aHexColourBecomesTheNearestChatColour() {
        val tag = Nametags.tagOf("#ff5555Staff", "Steve")
        assertThat(tag.color).isEqualTo(NamedTextColor.RED)
    }

    @Test
    fun colourAtTheEndIsInheritedAndSkipsEmptyText() {
        val c = Component.text("a", NamedTextColor.BLUE)
            .append(Component.text("b"))
            .append(Component.text("", NamedTextColor.GREEN))
        assertThat(Nametags.colorAtEnd(c)).isEqualTo(NamedTextColor.BLUE as TextColor)
        assertThat(Nametags.colorAtEnd(Component.text("plain"))).isNull()
    }
}
