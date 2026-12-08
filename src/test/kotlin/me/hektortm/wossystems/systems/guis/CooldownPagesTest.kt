package me.hektortm.wossystems.systems.guis

import me.hektortm.wossystems.systems.guis.model.GUIItemBehaviour
import me.hektortm.wossystems.systems.guis.model.GUIPage
import me.hektortm.wossystems.systems.guis.model.GUISlot
import me.hektortm.wossystems.systems.guis.model.GUISlotConfig
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The refresh redraws only pages that show a cooldown; each page is looked at once until a reload. */
class CooldownPagesTest {

    private fun config(name: String?, citemId: String? = null): GUISlotConfig =
        GUISlotConfig("shop", 0, 4, "0", null, 1, true, "STONE", name, "[]", null, null, null, false,
            listOf(), listOf(), listOf(), false, null, listOf(), listOf(),
            GUIItemBehaviour.PLAIN.copy(citemId = citemId))

    private fun page(vararg configs: GUISlotConfig): GUIPage =
        GUIPage("shop", 0, configs.mapIndexed { i, c -> GUISlot("shop", 0, i, true, listOf(c)) })

    @Test
    fun onlyAPageThatShowsACooldownIsRefreshed() {
        val pages = CooldownPages { listOf() }
        assertThat(pages.shows(page(config("Ready in {cooldowns.duration:daily}")))).isTrue()
        assertThat(pages.shows(page(config("Plain"), config("{stats.amount:kills}")))).isFalse()
    }

    @Test
    fun aCustomItemsTextsCount() {
        val pages = CooldownPages { id -> if (id == "chest") listOf("[\"{cooldowns.seconds:chest}\"]") else listOf() }
        assertThat(pages.shows(page(config("Chest", citemId = "chest")))).isTrue()
        assertThat(pages.shows(page(config("Wand", citemId = "wand")))).isFalse()
    }

    @Test
    fun eachPageIsLookedAtOnceUntilAReloadClearsIt() {
        var lookups = 0
        var lore = listOf("Plain")
        val pages = CooldownPages { lookups++; lore }
        val shop = page(config("Chest", citemId = "chest"))

        assertThat(pages.shows(shop)).isFalse()
        assertThat(pages.shows(shop)).isFalse()
        assertThat(lookups).isEqualTo(1)

        lore = listOf("{cooldowns.duration:chest}") // the custom item was edited and reloaded
        pages.clear()
        assertThat(pages.shows(shop)).isTrue()
        assertThat(lookups).isEqualTo(2)
    }
}
