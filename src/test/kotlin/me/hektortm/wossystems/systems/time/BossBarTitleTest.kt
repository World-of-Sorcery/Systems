package me.hektortm.wossystems.systems.time

import me.hektortm.wossystems.text.LettersBg
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.Style
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.entity.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID

class BossBarTitleTest {

    /** The pieces of the title as drawn: their text and their own style. */
    private fun pieces(title: Component): List<TextComponent> = title.children().map { it as TextComponent }

    /** All the drawn text of a title. */
    private fun text(title: Component): String = pieces(title).joinToString("") { it.content() }

    /** How often `part` is in `all` (Java's `split(part, -1).length - 1`). */
    private fun count(all: String, part: String): Int = all.split(part).size - 1

    /** The style of the piece that holds the boxed glyph of `c`. */
    private fun styleOf(title: Component, glyph: String): Style {
        for (piece in pieces(title)) {
            if (piece.content().contains(glyph)) return piece.style()
        }
        return fail("no piece holds $glyph")
    }

    private fun glyph(letter: Char): String = LettersBg.valueOf(letter.toString()).letter

    @Test
    fun theTitleIsTwoBoxesWithTheClockInTheSecond() {
        val all = text(BossBarManager.title("Duel", "12:34"))
        assertFalse(all.contains(LettersBg.CALENDER.letter), "the date box is gone")
        assertEquals(2, count(all, LettersBg.BORDER_LEFT.letter))
        assertEquals(2, count(all, LettersBg.BORDER_RIGHT.letter))
        assertTrue(all.indexOf(glyph('D')) < all.indexOf(CLOCK))
        assertTrue(all.indexOf(LettersBg.COLON.letter) > all.indexOf(CLOCK))
    }

    @Test
    fun twoEntriesAreTwoPairsOfBoxesInOrderEachWithItsOwnColour() {
        val title = BossBarManager.title(
            listOf(
                BossBarManager.Entry("&6Duel", "12:34"),
                BossBarManager.Entry("Next: &#ff8800Hunt", "2h 5m"),
            ),
        )
        val all = text(title)
        assertEquals(4, count(all, LettersBg.BORDER_LEFT.letter))
        assertEquals(2, count(all, CLOCK))
        // Duel, its clock, Next: Hunt, its clock.
        val duel = all.indexOf(glyph('D'))
        val firstClock = all.indexOf(CLOCK)
        val hunt = all.indexOf(glyph('H'))
        val secondClock = all.indexOf(CLOCK, firstClock + 1)
        assertTrue(duel < firstClock && firstClock < hunt && hunt < secondClock, all)
        assertEquals(NamedTextColor.GOLD, styleOf(title, glyph('D')).color())
        assertEquals(TextColor.fromHexString("#ff8800"), styleOf(title, glyph('H')).color())
        assertNull(styleOf(title, glyph('N')).color())
        assertNull(styleOf(title, LettersBg.FIVE.letter).color())
    }

    @Test
    fun anEntryWithoutACountdownIsOnlyItsNameBox() {
        val title = BossBarManager.title(
            listOf(
                BossBarManager.Entry("&6Duel", null),
                BossBarManager.Entry("Next: Hunt", "2h 5m"),
            ),
        )
        val all = text(title)
        assertEquals(3, count(all, LettersBg.BORDER_LEFT.letter), all)
        assertEquals(1, count(all, CLOCK), "only the next one has a clock")
        assertTrue(all.indexOf(glyph('H')) < all.indexOf(CLOCK), "the clock belongs to Next")

        val alone = text(BossBarManager.title(listOf(BossBarManager.Entry("Duel", null))))
        assertFalse(alone.contains(CLOCK))
        assertEquals(1, count(alone, LettersBg.BORDER_LEFT.letter))
    }

    @Test
    fun theTitleHasNoShadow() {
        assertEquals(ShadowColor.shadowColor(0), BossBarManager.title("Duel", "00:10").style().shadowColor())
    }

    @Test
    fun aColourCodeColoursTheName() {
        assertEquals(NamedTextColor.GOLD, styleOf(BossBarManager.title("&6Duel", "00:10"), glyph('D')).color())
        assertEquals(NamedTextColor.GOLD, styleOf(BossBarManager.title("§6Duel", "00:10"), glyph('D')).color())
    }

    @Test
    fun aHexCodeColoursTheName() {
        val orange = TextColor.fromHexString("#ff8800")
        assertEquals(orange, styleOf(BossBarManager.title("&#ff8800Duel", "00:10"), glyph('D')).color())
        assertEquals(orange, styleOf(BossBarManager.title("&#FF8800Duel", "00:10"), glyph('D')).color())
        assertEquals(orange, styleOf(BossBarManager.title("#ff8800Duel", "00:10"), glyph('D')).color())
        // The code itself is not drawn.
        val all = text(BossBarManager.title("&#ff8800Duel", "00:10"))
        assertFalse(all.contains(glyph('f')) || all.contains(LettersBg.EIGHT.letter), all)
    }

    @Test
    fun theNamesColourStopsAtItsBox() {
        val title = BossBarManager.title("Next: &#ff8800Duel", "12:34")
        assertNull(styleOf(title, glyph('N')).color(), "\"Next:\" keeps the default colour")
        assertNull(styleOf(title, CLOCK).color(), "the clock keeps the default colour")
        assertNull(styleOf(title, LettersBg.TWO.letter).color(), "the countdown keeps the default colour")
        assertNotEquals(TextDecoration.State.TRUE, styleOf(title, LettersBg.TWO.letter).decoration(TextDecoration.BOLD))
    }

    @Test
    fun formatsWorkLikeInChat() {
        val title = BossBarManager.title("&6&lA&rB&lC&cD", "00:10")
        assertEquals(NamedTextColor.GOLD, styleOf(title, glyph('A')).color())
        assertEquals(TextDecoration.State.TRUE, styleOf(title, glyph('A')).decoration(TextDecoration.BOLD))
        // &r resets everything.
        assertNull(styleOf(title, glyph('B')).color())
        assertNotEquals(TextDecoration.State.TRUE, styleOf(title, glyph('B')).decoration(TextDecoration.BOLD))
        // A colour after a format ends the format, as in chat.
        assertEquals(TextDecoration.State.TRUE, styleOf(title, glyph('C')).decoration(TextDecoration.BOLD))
        assertEquals(NamedTextColor.RED, styleOf(title, glyph('D')).color())
        assertNotEquals(TextDecoration.State.TRUE, styleOf(title, glyph('D')).decoration(TextDecoration.BOLD))
    }

    @Test
    fun anUnfinishedCodeIsDrawnAsText() {
        val title = BossBarManager.title("Duel & #12", "00:10")
        assertNull(styleOf(title, glyph('D')).color())
        val all = text(title)
        assertTrue(all.contains("&") && all.contains("#"), all)
    }

    @Test
    fun theBarIsOnScreenFromJoinSoItStaysAboveTheOthers() {
        // Boss bars stack in the order a player gets them: this one must come first, at join,
        // even while nothing is scheduled, and must stay when it has nothing to show.
        val bars = BossBarManager()
        val p = mock(Player::class.java)
        `when`(p.uniqueId).thenReturn(UUID.randomUUID())
        bars.createBossBar(p)
        val bar = bars.bar(p)!!
        verify(p).showBossBar(bar) // shown at join
        bars.hide(p)
        assertEquals(Component.empty(), bar.name())
        bars.show(p, "Duel", "00:10", 0.5f)
        assertEquals(0.5f, bar.progress())
        bars.hide(p)
        // Emptied, never taken away: taking it away and back would put it below the other bars.
        verify(p, never()).hideBossBar(any(BossBar::class.java))
        verify(p, times(1)).showBossBar(any(BossBar::class.java))
    }

    private companion object {
        val CLOCK: String = LettersBg.CLOCK.letter
    }
}
