package me.hektortm.wossystems.systems.quests

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The recipe menu's item names take the sequence title's colour codes (bug #41). */
class RecipeMenuNameTest {
    private fun plain(c: Component) = PlainTextComponentSerializer.plainText().serialize(c)

    /** The colour each visible character is drawn in, inherited from its parents as the client does. */
    private fun colours(c: Component, inherited: TextColor? = null): List<TextColor?> {
        val own = c.color() ?: inherited
        val text = if (c is net.kyori.adventure.text.TextComponent) c.content() else ""
        return text.map { own } + c.children().flatMap { colours(it, own) }
    }

    @Test
    fun colourCodesAreReadNotShown() {
        val name = RecipeMenu.itemName("&bThe Old &cMill", canStart = true)
        assertThat(plain(name)).isEqualTo("The Old Mill")
        assertThat(colours(name)).containsExactly(*(List(8) { NamedTextColor.AQUA } + List(4) { NamedTextColor.RED }).toTypedArray())
    }

    @Test
    fun hexColoursWork() {
        val name = RecipeMenu.itemName("<#FF8800>Sunrise", canStart = true)
        assertThat(plain(name)).isEqualTo("Sunrise")
        assertThat(colours(name).toSet()).containsExactly(TextColor.color(0xFF8800))
    }

    @Test
    fun aTitleWithoutCodesIsGoldWhenItCanStartAndGreyWhenNot() {
        assertThat(colours(RecipeMenu.itemName("Mill", canStart = true)).toSet()).containsExactly(NamedTextColor.GOLD)
        assertThat(colours(RecipeMenu.itemName("Mill", canStart = false)).toSet()).containsExactly(NamedTextColor.GRAY)
    }

    @Test
    fun theNameIsNotItalic() {
        assertThat(RecipeMenu.itemName("&bMill", canStart = true).decoration(TextDecoration.ITALIC))
            .isEqualTo(TextDecoration.State.FALSE)
    }

    @Test
    fun sequencesSortByTheirVisibleTitle() {
        assertThat(listOf("&cZebra", "&aApple", "Mango").sortedBy(RecipeMenu::sortKey))
            .containsExactly("&aApple", "Mango", "&cZebra")
    }
}
