package me.hektortm.wossystems.systems.magic.ring

import me.hektortm.wossystems.systems.resourcepack.Shift

/**
 * The spell ring as title text (magic spec §5.2; proven by the 2026-10-23 spike). The game
 * draws a title 4x around the screen centre, so the ring is placed in title units (1 u =
 * 4 GUI px, origin on the crosshair). The pictures and their heights are in the resource
 * pack the API builds (`api/internal/resourcepack/ring.go`: same numbers): font
 * `wos:ring` holds the frames, shades, key badges and the shift characters, font
 * `wos:ring_icon_<row>` every font icon at one of the five slot heights, under the
 * icon's own character. Each part is placed with shift characters; the text's net
 * advance is 0, so the game centres it on the crosshair.
 */
object RingLayout {

    /** The eight slot centres (x, y in u), clockwise from the top. */
    private val POS = listOf(0 to -12, 8 to -8, 12 to 0, 8 to 8, 0 to 12, -8 to 8, -12 to 0, -8 to -8)

    /** The heights of the icon fonts' rows. */
    private val ROWS = listOf(-12, -8, 0, 8, 12)
    const val FRAME_W = 8
    const val ICON_W = 6
    const val BADGE_W = 4

    /** One slot: the icon's character (-1: empty), selected, shaded (can't be cast now), its number key. */
    data class Slot(val iconCodepoint: Int, val selected: Boolean, val shaded: Boolean, val key: Int)

    /** A run of text in one font ("ring" or "ring_icon_<row>", namespace wos). */
    data class Part(val text: String, val font: String)

    /** The icon font row of a ring position. */
    fun rowOf(pos: Int): Int {
        val r = ROWS.indexOf(POS[pos].second)
        require(r >= 0) { "no row for position $pos" }
        return r
    }

    /** The title text for eight slots (position 0 = top, clockwise). */
    fun parts(slots: List<Slot>): List<Part> {
        val b = Builder()
        for ((p, s) in slots.take(POS.size).withIndex()) {
            val cx = POS[p].first
            b.glyph("ring", cx - FRAME_W / 2, (if (s.selected) 0xE008 else 0xE000) + p, FRAME_W)
            if (s.iconCodepoint >= 0) b.glyph("ring_icon_" + rowOf(p), cx - ICON_W / 2, s.iconCodepoint, ICON_W)
            if (s.shaded) b.glyph("ring", cx - FRAME_W / 2, 0xE010 + p, FRAME_W)
            val key = s.key.coerceIn(1, 9)
            b.glyph("ring", cx * 3 / 2 - BADGE_W / 2, 0xE100 + (key - 1) * 8 + p, BADGE_W)
        }
        b.shift(-b.pen)
        return b.finish()
    }

    /** Collects parts, merging neighbours of one font, and tracks the pen (u). */
    private class Builder {
        private val parts = ArrayList<Part>()
        private val text = StringBuilder()
        private var font = "ring"
        var pen = 0
            private set

        fun glyph(f: String, left: Int, codepoint: Int, width: Int) {
            shift(left - pen)
            use(f)
            text.appendCodePoint(codepoint)
            pen = left + width + 1
        }

        /** Shift characters live in the ring font only. */
        fun shift(px: Int) {
            if (px == 0) return
            val s = checkNotNull(Shift.of(px)) { "shift out of range: $px" }
            use("ring")
            text.append(s)
        }

        private fun use(f: String) {
            if (f == font) return
            if (text.isNotEmpty()) parts.add(Part(text.toString(), font))
            text.setLength(0)
            font = f
        }

        fun finish(): List<Part> {
            if (text.isNotEmpty()) parts.add(Part(text.toString(), font))
            return parts
        }
    }
}
