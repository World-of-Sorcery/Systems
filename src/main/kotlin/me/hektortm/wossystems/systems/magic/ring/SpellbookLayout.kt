package me.hektortm.wossystems.systems.magic.ring

import me.hektortm.wossystems.systems.magic.MagicRules
import java.util.Locale

/**
 * Where things sit in the spellbook's two screens (spec 2026-11-11 §3, §4), and the rules of
 * binding. Pure, so it is tested without a server.
 */
object SpellbookLayout {

    /** The main screen's ring slots by ring position: 0 = the HUD ring's top, then clockwise. */
    val RING_SLOTS = listOf(3, 5, 16, 43, 50, 48, 37, 10)
    const val SKIN = 22
    const val WAND = 31
    const val PAGE_ARROW = 53

    /** The picker: learned spells in slots 0–44, then the bottom row's controls. */
    const val PER_PAGE = 45
    const val BACK = 45
    const val PREV = 48
    const val CLEAR = 49
    const val NEXT = 50

    /** The search button. */
    const val SEARCH = 53

    /** The longest search a player can type. */
    const val SEARCH_MAX = 32

    /** The ring position (0–7) of a main screen slot, or -1. */
    fun posOfSlot(raw: Int): Int = RING_SLOTS.indexOf(raw)

    /** The loadout index (0–15) of a ring position on a page (0 or 1). */
    fun loadoutIndex(page: Int, pos: Int): Int = page * MagicRules.SLOTS + pos

    /** Puts the spell on [index], taking it off every other slot (one slot per spell); "" empties it. */
    fun assign(loadout: Array<String>, index: Int, spellId: String) {
        if (spellId.isNotEmpty()) {
            for (i in loadout.indices) {
                if (spellId == loadout[i]) loadout[i] = ""
            }
        }
        loadout[index] = spellId
    }

    /** How many picker pages [known] spells fill (at least one). */
    fun pickerPages(known: Int): Int = maxOf(1, (known + PER_PAGE - 1) / PER_PAGE)

    /**
     * The spells whose plain name holds [query] anywhere, ignoring case, in their order;
     * an empty (or blank) query keeps them all. Only names are searched (owner, 2026-11-11).
     */
    fun search(ids: List<String>, plainNameOf: (String) -> String?, query: String?): List<String> {
        val q = query?.trim()?.lowercase(Locale.ROOT) ?: ""
        if (q.isEmpty()) return ids
        return ids.filter { plainNameOf(it)?.lowercase(Locale.ROOT)?.contains(q) == true }
    }

    /** The spells on picker page [page] (empty past the last). */
    fun pickerSlice(known: List<String>, page: Int): List<String> {
        val from = page * PER_PAGE
        if (page < 0 || from >= known.size) return listOf()
        return known.subList(from, minOf(known.size, from + PER_PAGE))
    }
}
