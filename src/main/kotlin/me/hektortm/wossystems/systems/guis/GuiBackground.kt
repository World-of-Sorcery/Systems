package me.hektortm.wossystems.systems.guis

import me.hektortm.wossystems.systems.guis.model.BackgroundRule
import me.hektortm.wossystems.systems.resourcepack.Glyph
import me.hektortm.wossystems.systems.resourcepack.Shift
import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.Component
import java.util.function.Predicate

/**
 * The pure rules of GUI backgrounds: the title prefix that draws one, which one to show, whether it fits.
 * Also used by the plugin's own screens (the spellbook and the spell picker, through [titleWith]).
 */
object GuiBackground {

    /**
     * The colour code, a shift to the picture's left edge, the glyph and a shift back to
     * where the title text normally starts (x = 8). The picture is centred on the 176 px
     * window (`shift1 = -8 - floor((W-176)/2) + offsetX`); the pen stands at
     * `8 + shift1 + W + 1` after the glyph, so `shift2 = -(shift1 + W + 1)`.
     * W = 176 and offset 0 give -8 and -169. "&f" keeps the picture uncoloured; "&r"
     * resets for the title text. Null (draw no background) for a glyph without a codepoint
     * or when a shift is beyond what the shift font can draw (|px| above 1023).
     */
    @JvmStatic
    fun titlePrefix(g: Glyph): String? {
        if (g.codepoint <= 0) return null
        val shift1 = -8 - Math.floorDiv(g.width - 176, 2) + g.offsetX
        val shift2 = -(shift1 + g.width + 1)
        val to = Shift.of(shift1)
        val back = Shift.of(shift2)
        if (to == null || back == null) return null
        return "&f" + to + g.character() + back + "&r"
    }

    /** The override if set, else the first rule that passes, else the GUI's own; null for none. */
    @JvmStatic
    fun choose(override: String?, rules: List<BackgroundRule>, passes: Predicate<BackgroundRule>, own: String?): String? {
        if (override != null) return override
        for (rule in rules) {
            if (passes.test(rule)) return rule.background
        }
        return own
    }

    /** True for a published background glyph made for a GUI of exactly `rows` rows, or for any size (rows 0: the API sends none). */
    @JvmStatic
    fun fits(g: Glyph?, rows: Int): Boolean =
        g != null && g.codepoint > 0 && "background" == g.kind && (g.rows == rows || g.rows == 0)

    /**
     * The title with background `g` drawn behind a screen of `rows` rows; the title
     * itself (same object) when `g` is null, not a background for these rows or can't be drawn.
     */
    @JvmStatic
    fun titleWith(g: Glyph?, rows: Int, title: Component): Component {
        val prefix = if (fits(g, rows)) titlePrefix(g!!) else null
        return if (prefix == null) title else Component.empty().append(ColorText.component(prefix)).append(title)
    }
}
