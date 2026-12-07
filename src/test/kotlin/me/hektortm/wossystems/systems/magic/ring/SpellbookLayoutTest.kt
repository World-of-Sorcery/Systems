package me.hektortm.wossystems.systems.magic.ring

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class SpellbookLayoutTest {

    @Test
    fun searchMatchesThePlainNameAnywhereIgnoringCase() {
        assertThat(SpellbookLayout.search(KNOWN, NAMES::get, "FIRE")).containsExactly("fireball", "wildfire")
        assertThat(SpellbookLayout.search(KNOWN, NAMES::get, " nova ")).containsExactly("nova")
        assertThat(SpellbookLayout.search(KNOWN, NAMES::get, "zzz")).isEmpty()
    }

    @Test
    fun anEmptySearchKeepsEverySpell() {
        assertThat(SpellbookLayout.search(KNOWN, NAMES::get, "")).isEqualTo(KNOWN)
        assertThat(SpellbookLayout.search(KNOWN, NAMES::get, "   ")).isEqualTo(KNOWN)
        assertThat(SpellbookLayout.search(KNOWN, NAMES::get, null)).isEqualTo(KNOWN)
    }

    @Test
    fun theSearchButtonSitsBottomRightOfThePicker() {
        assertThat(SpellbookLayout.SEARCH).isEqualTo(53)
        assertThat(SpellbookLayout.SEARCH_MAX).isEqualTo(32)
    }

    @Test
    fun ringSlotsFollowTheRingClockwiseFromTheTop() {
        assertThat(SpellbookLayout.RING_SLOTS).containsExactly(3, 5, 16, 43, 50, 48, 37, 10)
        assertThat(SpellbookLayout.posOfSlot(3)).isEqualTo(0)
        assertThat(SpellbookLayout.posOfSlot(16)).isEqualTo(2)
        assertThat(SpellbookLayout.posOfSlot(10)).isEqualTo(7)
        assertThat(SpellbookLayout.posOfSlot(SpellbookLayout.SKIN)).isEqualTo(-1)
        assertThat(SpellbookLayout.posOfSlot(SpellbookLayout.WAND)).isEqualTo(-1)
        assertThat(SpellbookLayout.posOfSlot(SpellbookLayout.PAGE_ARROW)).isEqualTo(-1)
        assertThat(SpellbookLayout.posOfSlot(-999)).isEqualTo(-1)
    }

    @Test
    fun theFixedSlotsAreTheOwnersLayout() {
        assertThat(SpellbookLayout.SKIN).isEqualTo(22)
        assertThat(SpellbookLayout.WAND).isEqualTo(31)
        assertThat(SpellbookLayout.PAGE_ARROW).isEqualTo(53)
        assertThat(listOf(SpellbookLayout.BACK, SpellbookLayout.PREV, SpellbookLayout.CLEAR, SpellbookLayout.NEXT))
            .containsExactly(45, 48, 49, 50)
    }

    @Test
    fun loadoutIndexIsPageTimesEightPlusPosition() {
        assertThat(SpellbookLayout.loadoutIndex(0, 0)).isEqualTo(0)
        assertThat(SpellbookLayout.loadoutIndex(1, 2)).isEqualTo(10)
        assertThat(SpellbookLayout.loadoutIndex(1, 7)).isEqualTo(15)
    }

    @Test
    fun assigningMovesASpellFromItsOtherSlot() {
        val l = Array(16) { "" }
        l[9] = "fire"
        SpellbookLayout.assign(l, 0, "fire")
        assertThat(l[0]).isEqualTo("fire")
        assertThat(l[9]).isEmpty()
        assertThat(l.count { it == "fire" }).isEqualTo(1)
    }

    @Test
    fun assigningEmptyClearsTheSlot() {
        val l = Array(16) { "" }
        l[0] = "fire"
        l[3] = "ice"
        SpellbookLayout.assign(l, 0, "")
        assertThat(l[0]).isEmpty()
        assertThat(l[3]).isEqualTo("ice")
    }

    @Test
    fun thePickerPagesHold45Spells() {
        assertThat(SpellbookLayout.PER_PAGE).isEqualTo(45)
        assertThat(SpellbookLayout.pickerPages(0)).isEqualTo(1)
        assertThat(SpellbookLayout.pickerPages(45)).isEqualTo(1)
        assertThat(SpellbookLayout.pickerPages(46)).isEqualTo(2)
        val known = (1..46).map { "s$it" }
        assertThat(SpellbookLayout.pickerSlice(known, 0)).hasSize(45).startsWith("s1").endsWith("s45")
        assertThat(SpellbookLayout.pickerSlice(known, 1)).containsExactly("s46")
        assertThat(SpellbookLayout.pickerSlice(known, 2)).isEmpty()
        assertThat(SpellbookLayout.pickerSlice(listOf(), 0)).isEmpty()
    }

    private companion object {
        val NAMES = mapOf("fireball" to "Fireball", "wildfire" to "Wildfire", "nova" to "Frost Nova")
        val KNOWN = listOf("fireball", "nova", "wildfire")
    }
}
