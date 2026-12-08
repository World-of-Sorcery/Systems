package me.hektortm.wossystems.systems.magic.ring

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RingLayoutTest {

    @Test
    fun theNetAdvanceIsZeroSoTheTitleStartsAtTheCentre() {
        val s = slots()
        s[0] = RingLayout.Slot(0xE900, true, false, 2)
        s[5] = RingLayout.Slot(0xE901, false, true, 7)
        assertThat(RingLayout.parts(s).sumOf(::advance)).isZero()
        assertThat(RingLayout.parts(slots()).sumOf(::advance)).isZero()
    }

    @Test
    fun iconsUseTheirRowFont() {
        assertThat((0..7).map(RingLayout::rowOf)).containsExactly(0, 1, 2, 3, 4, 3, 2, 1)
        val s = slots()
        s[3] = RingLayout.Slot(0xE905, false, false, 5)
        assertThat(RingLayout.parts(s)).anyMatch { it.font == "ring_icon_3" && ch(0xE905) in it.text }
    }

    @Test
    fun framesShadesAndBadgesUseTheRingCharacters() {
        val s = slots()
        s[2] = RingLayout.Slot(0xE900, true, true, 4)
        val ring = RingLayout.parts(s).filter { it.font == "ring" }.joinToString("") { it.text }
        assertThat(ring).contains(ch(0xE008 + 2)) // selected frame at position 2
        assertThat(ring).doesNotContain(ch(0xE000 + 2))
        assertThat(ring).contains(ch(0xE010 + 2)) // shade
        assertThat(ring).contains(ch(0xE100 + 3 * 8 + 2)) // key 4 at position 2
        assertThat(ring).contains(ch(0xE000)) // position 0's normal frame
    }

    private companion object {
        /** The advance of a part's text: shift characters by their value, glyphs by the art's widths. */
        fun advance(part: RingLayout.Part): Int = part.text.codePoints().toArray().sumOf { cp ->
            when {
                cp in 0xF801..0xF80A -> -(1 shl (cp - 0xF801))
                cp in 0xF821..0xF82A -> 1 shl (cp - 0xF821)
                part.font != "ring" -> RingLayout.ICON_W + 1
                cp >= 0xE100 -> RingLayout.BADGE_W + 1
                else -> RingLayout.FRAME_W + 1
            }
        }

        /** Eight empty slots with keys 2–9. */
        fun slots(): MutableList<RingLayout.Slot> = MutableList(8) { RingLayout.Slot(-1, false, false, it + 2) }

        fun ch(cp: Int): String = String(Character.toChars(cp))
    }
}
