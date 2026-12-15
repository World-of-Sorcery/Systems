package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.placeholder.Placeholders
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class FishSizeTest {

    private val line: (Double) -> Component = { Component.text("Size: $it cm") }

    private fun lore(vararg texts: String): List<Component> = texts.map { Component.text(it) }

    private fun plain(lore: List<Component>): List<String> = lore.map { PlainTextComponentSerializer.plainText().serialize(it) }

    @Test
    fun noSizeLeavesLoreUnchanged() {
        val before = lore("a", "b")
        assertThat(FishSize.withSizeLine(before, null, line)).isEqualTo(before)
        assertThat(FishSize.withSizeLine(emptyList(), null, line)).isEmpty()
    }

    @Test
    fun sizeAppendsOneLineAfterTheItemsOwnLore() {
        assertThat(plain(FishSize.withSizeLine(lore("a", "b"), 12.5, line))).containsExactly("a", "b", "Size: 12.5 cm")
        assertThat(plain(FishSize.withSizeLine(emptyList(), 3.0, line))).containsExactly("Size: 3.0 cm")
    }

    @Test
    fun applyingTwiceKeepsOneLine() {
        val once = FishSize.withSizeLine(lore("a"), 12.5, line)
        val twice = FishSize.withSizeLine(once, 12.5, line, oldLines = 1)
        assertThat(plain(twice)).containsExactly("a", "Size: 12.5 cm")
    }

    @Test
    fun anOldLineIsReplacedByTheFreshOne() {
        val once = FishSize.withSizeLine(lore("a"), 12.5, line)
        assertThat(plain(FishSize.withSizeLine(once, 20.0, line, oldLines = 1))).containsExactly("a", "Size: 20.0 cm")
    }

    @Test
    fun noSizeRemovesTheOldLines() {
        val once = FishSize.withSizeLine(lore("a"), 12.5, line)
        assertThat(plain(FishSize.withSizeLine(once, null, line, oldLines = 1))).containsExactly("a")
    }

    @Test
    fun oldLinesNeverDropMoreThanTheLoreHolds() {
        assertThat(plain(FishSize.withSizeLine(lore("a"), 1.0, line, oldLines = 5))).containsExactly("Size: 1.0 cm")
        assertThat(plain(FishSize.withSizeLine(lore("a"), 1.0, line, oldLines = -2))).containsExactly("a", "Size: 1.0 cm")
    }

    @Test
    fun detectsSizePlaceholderInTemplates() {
        assertThat(FishSize.hasPlaceholder(null, """[["&7Size: {size} cm","&8Common"]]""")).isTrue()
        assertThat(FishSize.hasPlaceholder("&bFish ({size} cm)", null)).isTrue()
        assertThat(FishSize.hasPlaceholder("&bFish", """[["&7No size token"]]""")).isFalse()
        assertThat(FishSize.hasPlaceholder(null, null)).isFalse()
    }

    @Test
    fun lookupReplacesSizeTokenWhenPresentAndDelegatesOtherwise() {
        val fallback: (Placeholders.Token) -> String? = { if (it.raw == "player_name") "Steve" else null }
        val sized = FishSize.lookup(12.5, fallback)
        assertThat(Placeholders.replace("Size: {size} cm for {player_name}", sized)).isEqualTo("Size: 12.5 cm for Steve")

        val unsized = FishSize.lookup(null, fallback)
        assertThat(Placeholders.replace("Size: {size} cm for {player_name}", unsized)).isEqualTo("Size: {size} cm for Steve")
    }
}
