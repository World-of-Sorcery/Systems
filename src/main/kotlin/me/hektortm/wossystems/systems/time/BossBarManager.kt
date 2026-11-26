package me.hektortm.wossystems.systems.time

import me.hektortm.wossystems.text.LettersBg
import me.hektortm.wossystems.text.LettersBg.BORDER_LEFT
import me.hektortm.wossystems.text.LettersBg.BORDER_RIGHT
import me.hektortm.wossystems.text.LettersBg.CLOCK
import me.hektortm.wossystems.text.LettersBg.NEGATIVE_SPACE
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.Style
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import net.kyori.adventure.text.serializer.legacy.LegacyFormat
import org.bukkit.entity.Player
import java.util.UUID

/**
 * The activity boss bar: the running activity with the time left, or the next one with a
 * countdown (what to show is decided by [TimeEvents]). One bar per player, drawn in the
 * resource pack's boxed font.
 *
 * Boss bars stack in the order a player was given them, so this one is given at join (before
 * the region bar) and kept for the whole visit: with nothing to show it is just empty.
 */
class BossBarManager {

    /** `[label] [clock countdown]`; without a countdown (null) just `[label]`. */
    @JvmRecord
    data class Entry(val label: String?, val countdown: String?)

    private val playerBars = HashMap<UUID, BossBar>()

    fun createBossBar(p: Player) {
        val timeBar = BossBar.bossBar(
            Component.empty(),
            1.0f,
            BossBar.Color.WHITE,
            BossBar.Overlay.PROGRESS,
        )
        timeBar.addViewer(p)
        playerBars[p.uniqueId] = timeBar
    }

    /**
     * Shows the entries side by side, each as `[label] [clock countdown]` (labels may hold
     * colour codes, `&#rrggbb` and formats). `progress` is how full the bar is, 0 to 1.
     * No entries: the bar is emptied.
     */
    fun show(p: Player, entries: List<Entry>, progress: Float) {
        val bossBar = playerBars[p.uniqueId] ?: return
        if (entries.isEmpty()) {
            hide(p)
            return
        }
        bossBar.name(title(entries))
        bossBar.progress(maxOf(0f, minOf(1f, progress)))
    }

    /** One entry: `[left] [clock right]`. */
    fun show(p: Player, left: String?, right: String?, progress: Float) {
        show(p, listOf(Entry(left, right)), progress)
    }

    /** Empties the bar (nothing is running and nothing is coming); it keeps its place on screen. */
    fun hide(p: Player) {
        val bossBar = playerBars[p.uniqueId] ?: return
        bossBar.name(Component.empty())
        bossBar.progress(1f)
    }

    fun removeBossBar(p: Player) {
        playerBars.remove(p.uniqueId)?.removeViewer(p)
    }

    /** The player's bar, for tests. */
    fun bar(p: Player): BossBar? = playerBars[p.uniqueId]

    companion object {
        /** [title] of one entry. */
        @JvmStatic
        fun title(left: String?, right: String?): Component = title(listOf(Entry(left, right)))

        /**
         * The bar's text: per entry `[label]  [clock countdown]`, entries a little further apart,
         * in the boxed font and without a shadow (the boxes carry their own). Each box is its own
         * piece, so a colour in a label ends with it.
         */
        @JvmStatic
        fun title(entries: List<Entry>): Component {
            val neg = NEGATIVE_SPACE.letter
            val out = Component.text().shadowColor(ShadowColor.shadowColor(0))
            for ((i, entry) in entries.withIndex()) {
                out.append(Component.text((if (i > 0) "    " else "") + BORDER_LEFT.letter + neg))
                    .append(boxed(entry.label!!).children())
                    .append(Component.text(BORDER_RIGHT.letter))
                val countdown = entry.countdown ?: continue
                out.append(Component.text("  " + BORDER_LEFT.letter + neg + CLOCK.letter + neg))
                    .append(boxed(countdown).children())
                    .append(Component.text(BORDER_RIGHT.letter))
            }
            return out.build()
        }

        /**
         * `text` in the boxed font, one piece per stretch of one style. Understands what chat
         * does: `&6` / `§6` colours, `&l` and the other formats, `&r`, and hex
         * colours as `&#rrggbb`, `§#rrggbb` or `#rrggbb`. A colour ends the formats
         * before it, as in chat.
         */
        private fun boxed(text: String): TextComponent {
            val out = Component.text()
            val run = StringBuilder()
            var style = Style.empty()
            var i = 0
            while (i < text.length) {
                val c = text[i]
                val code = (c == '&' || c == '§') && i + 1 < text.length
                val hex = if (code) hexAt(text, i + 1) else hexAt(text, i)
                if (hex != null) {
                    flush(out, run, style)
                    style = Style.style(hex)
                    i += if (code) 8 else 7
                    continue
                }
                val format: LegacyFormat? = if (code) LegacyComponentSerializer.parseChar(text[i + 1]) else null
                if (format != null) {
                    flush(out, run, style)
                    style = apply(style, format)
                    i += 2
                    continue
                }
                run.append(glyph(c)).append(NEGATIVE_SPACE.letter)
                i++
            }
            flush(out, run, style)
            return out.build()
        }

        private fun apply(style: Style, format: LegacyFormat): Style {
            if (format.reset()) return Style.empty()
            val color = format.color()
            if (color != null) return Style.style(color)
            val decoration = format.decoration()
            if (decoration != null) return style.decoration(decoration, true)
            return style
        }

        /** The colour of a `#rrggbb` starting at `at`, or null. */
        private fun hexAt(text: String, at: Int): TextColor? {
            if (at + 7 > text.length || text[at] != '#') return null
            return TextColor.fromHexString(text.substring(at, at + 7))
        }

        private fun flush(out: TextComponent.Builder, run: StringBuilder, style: Style) {
            if (run.isEmpty()) return
            out.append(Component.text(run.toString(), style))
            run.setLength(0)
        }

        /** The boxed glyph of a letter, digit, space or colon; any other character as it is. */
        private fun glyph(c: Char): String {
            val letter: LettersBg? = when {
                Character.isLetter(c) -> try {
                    LettersBg.valueOf(c.toString())
                } catch (ignored: IllegalArgumentException) {
                    null // a letter the font has no box for: drawn as it is
                }
                Character.isDigit(c) -> when (c) {
                    '0' -> LettersBg.ZERO
                    '1' -> LettersBg.ONE
                    '2' -> LettersBg.TWO
                    '3' -> LettersBg.THREE
                    '4' -> LettersBg.FOUR
                    '5' -> LettersBg.FIVE
                    '6' -> LettersBg.SIX
                    '7' -> LettersBg.SEVEN
                    '8' -> LettersBg.EIGHT
                    '9' -> LettersBg.NINE
                    else -> null
                }
                c == ' ' -> LettersBg.SPACE
                c == ':' -> LettersBg.COLON
                c == '|' -> LettersBg.PIPE
                else -> null
            }
            return letter?.letter ?: c.toString()
        }
    }
}
