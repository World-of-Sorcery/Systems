package me.hektortm.wossystems.systems.guis

import me.hektortm.wossystems.systems.guis.model.CheckType
import me.hektortm.wossystems.systems.guis.model.GUICheck
import me.hektortm.wossystems.systems.guis.model.GUIItemBehaviour
import me.hektortm.wossystems.systems.guis.model.GUISlotConfig
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.event.inventory.ClickType
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.function.UnaryOperator

/** Unit tests for [GuiRules]: click lists, post-use, fluid layout, requirements, looks. */
class GuiRulesTest {

    private fun behaviour(costCurrency: String?, cost: Int, trade: GUIItemBehaviour.Trade, shiftRight: List<String>, drop: List<String>): GUIItemBehaviour =
        GUIItemBehaviour(null, null, true, "citem", costCurrency, cost, true, null, listOf(), listOf("shift-left"), shiftRight, drop, trade, true, "default", null)

    private fun player(freeSlots: Int, citems: Map<String, Int>, balances: Map<String, Long>): GuiRules.PlayerState =
        object : GuiRules.PlayerState {
            override fun freeSlots(): Int = freeSlots
            override fun citemCount(citemId: String): Int = citems.getOrDefault(citemId, 0)
            override fun balance(currency: String): Long = balances.getOrDefault(currency, 0L)
        }

    private fun config(global: List<String>, left: List<String>, right: List<String>, b: GUIItemBehaviour): GUISlotConfig =
        GUISlotConfig("shop", 0, 4, "0", "ALWAYS", 1, true, "STONE", "Stone", "[]", null, null, null, false,
            null, global, right, left, false, null, listOf(), listOf(), b)

    @Nested
    inner class ClickLists {
        private val item = config(listOf("any"), listOf("left"), listOf(),
            behaviour(null, 0, GUIItemBehaviour.Trade.NONE, listOf("shift"), listOf("drop")))

        @Test
        fun eachClickTypeRunsItsOwnList() {
            assertThat(GuiRules.actionsFor(ClickType.LEFT, item)).containsExactly("left")
            assertThat(GuiRules.actionsFor(ClickType.SHIFT_LEFT, item)).containsExactly("shift-left")
            assertThat(GuiRules.actionsFor(ClickType.SHIFT_RIGHT, item)).containsExactly("shift")
            assertThat(GuiRules.actionsFor(ClickType.DROP, item)).containsExactly("drop")
            assertThat(GuiRules.actionsFor(ClickType.CONTROL_DROP, item)).containsExactly("drop")
        }

        @Test
        fun aClickTypeWithoutAListRunsTheAnyClickList() {
            assertThat(GuiRules.actionsFor(ClickType.RIGHT, item)).containsExactly("any") // right list is empty
            assertThat(GuiRules.actionsFor(ClickType.MIDDLE, item)).containsExactly("any")
        }
    }

    @Nested
    inner class PostUse {
        @Test
        fun itemSettingWinsOverTheGuis() {
            assertThat(GuiRules.afterClick("close", null, "stay", null, 0, 3)).isInstanceOf(GuiRules.Close::class.java)
            assertThat(GuiRules.afterClick("gui", "bank", "stay", null, 0, 3)).isEqualTo(GuiRules.OpenGui("bank"))
        }

        @Test
        fun defaultUsesTheGuis() {
            assertThat(GuiRules.afterClick("default", null, "page", "2", 0, 3)).isEqualTo(GuiRules.OpenPage(2))
            assertThat(GuiRules.afterClick("default", null, "stay", null, 1, 3)).isInstanceOf(GuiRules.Redraw::class.java)
        }

        @Test
        fun nextAndPreviousStopAtTheEnds() {
            assertThat(GuiRules.afterClick("next", null, "stay", null, 1, 3)).isEqualTo(GuiRules.OpenPage(2))
            assertThat(GuiRules.afterClick("next", null, "stay", null, 2, 3)).isInstanceOf(GuiRules.Redraw::class.java)
            assertThat(GuiRules.afterClick("previous", null, "stay", null, 1, 3)).isEqualTo(GuiRules.OpenPage(0))
            assertThat(GuiRules.afterClick("previous", null, "stay", null, 0, 3)).isInstanceOf(GuiRules.Redraw::class.java)
        }

        @Test
        fun aBadTargetRedrawsInstead() {
            assertThat(GuiRules.afterClick("page", "two", "stay", null, 0, 3)).isInstanceOf(GuiRules.Redraw::class.java)
            assertThat(GuiRules.afterClick("page", "7", "stay", null, 0, 3)).isInstanceOf(GuiRules.Redraw::class.java)
            assertThat(GuiRules.afterClick("gui", " ", "stay", null, 0, 3)).isInstanceOf(GuiRules.Redraw::class.java)
        }
    }

    @Nested
    inner class PageSound {
        private val flip = GuiRules.PAGE_TURN_SOUND

        @Test
        fun goingToAnotherPagePlaysTheGuisSound() {
            assertThat(GuiRules.pageSound(GuiRules.OpenPage(1), flip, null)).isEqualTo(flip)
            assertThat(GuiRules.pageSound(GuiRules.OpenPage(1), " wos:custom.flip ", " ")).isEqualTo("wos:custom.flip")
        }

        @Test
        fun notWithoutASoundOrWhenTheItemHasItsOwn() {
            assertThat(GuiRules.pageSound(GuiRules.OpenPage(1), "", null)).isNull()
            assertThat(GuiRules.pageSound(GuiRules.OpenPage(1), null, null)).isNull()
            assertThat(GuiRules.pageSound(GuiRules.OpenPage(1), flip, "minecraft:ui.button.click")).isNull()
        }

        @Test
        fun notWhenTheClickStaysClosesOrOpensAnotherGui() {
            assertThat(GuiRules.pageSound(GuiRules.Redraw(), flip, null)).isNull() // also "next" on the last page
            assertThat(GuiRules.pageSound(GuiRules.Close(), flip, null)).isNull()
            assertThat(GuiRules.pageSound(GuiRules.OpenGui("bank"), flip, null)).isNull()
        }
    }

    @Nested
    inner class LiveRefresh {
        @Test
        fun aPageWithACooldownPlaceholderIsRefreshed() {
            assertThat(GuiRules.showsCooldown(listOf(null, "§7Ready in {cooldowns.duration:daily}"))).isTrue()
            assertThat(GuiRules.showsCooldown(listOf("[\"{cooldowns.seconds:chest}\"]"))).isTrue()
        }

        @Test
        fun otherPlaceholdersAreNot() {
            assertThat(GuiRules.showsCooldown(listOf("{stats.amount:kills}", "{cooldowns.duration}", "plain"))).isFalse()
            assertThat(GuiRules.showsCooldown(listOf())).isFalse()
        }
    }

    @Nested
    inner class PlayerView {
        private val stay: GuiRules.After = GuiRules.Redraw()

        @Test
        fun aCommandThatOpensAGuiIsAMove() {
            assertThat(GuiRules.viewMove(listOf("send_message hi", "gui open @p bank"), "Xyz", stay))
                .isEqualTo(GuiRules.OpenGui("bank", 0))
            assertThat(GuiRules.viewMove(listOf("\"gui open xyz bank:2\""), "Xyz", stay)).isEqualTo(GuiRules.OpenGui("bank", 2))
            assertThat(GuiRules.viewMove(listOf("gui open @p bank:two"), "Xyz", stay)).isEqualTo(GuiRules.OpenGui("bank", 0))
        }

        @Test
        fun closingIsAMove() {
            assertThat(GuiRules.viewMove(listOf("close_gui"), "Xyz", stay)).isInstanceOf(GuiRules.Close::class.java)
        }

        @Test
        fun aCommandWinsOverThePostUse() {
            assertThat(GuiRules.viewMove(listOf("gui open @p bank"), "Xyz", GuiRules.OpenPage(1)))
                .isEqualTo(GuiRules.OpenGui("bank", 0))
        }

        @Test
        fun otherCommandsLeadWhereThePostUseDoes() {
            val actions = listOf("eco give @p gold 5", "gui open Someone bank", "gui open @p", "cgive @p gui 1")
            assertThat(GuiRules.viewMove(actions, "Xyz", stay)).isSameAs(stay)
            assertThat(GuiRules.viewMove(actions, "Xyz", GuiRules.OpenPage(1))).isEqualTo(GuiRules.OpenPage(1))
            assertThat(GuiRules.viewMove(listOf(), "Xyz", stay)).isSameAs(stay)
        }
    }

    @Nested
    inner class Layout {
        @Test
        fun staticKeepsEveryItemAtItsSlot() {
            assertThat(GuiRules.layout(listOf(13, 4, 22), 27, false)).isEqualTo(mapOf(4 to 4, 13 to 13, 22 to 22))
        }

        @Test
        fun fluidFillsFromTheFirstSlotInSlotOrder() {
            assertThat(GuiRules.layout(listOf(13, 4, 22), 27, true)).containsExactly(
                java.util.Map.entry(0, 4), java.util.Map.entry(1, 13), java.util.Map.entry(2, 22))
        }

        @Test
        fun onlyAsManyAsFit() {
            assertThat(GuiRules.layout(listOf(0, 1, 2, 30), 9, false)).containsOnlyKeys(0, 1, 2)
            assertThat(GuiRules.layout(listOf(5, 6, 7), 2, true)).containsOnlyKeys(0, 1)
        }
    }

    @Nested
    inner class Requirements {
        private val trade = GUIItemBehaviour.Trade(
            listOf(GUIItemBehaviour.Entry("citem", "bass", 3), GUIItemBehaviour.Entry("currency", "gold", 20)),
            listOf(GUIItemBehaviour.Entry("citem", "stew", 1)), false)

        @Test
        fun costAndTradeAddUpPerCurrency() {
            val b = behaviour("gold", 25, trade, listOf(), listOf())
            assertThat(GuiRules.charges(b)).isEqualTo(mapOf("currency:gold" to 45L, "citem:bass" to 3L))
            assertThat(GuiRules.firstUnmet(listOf(), b, player(0, mapOf("bass" to 3), mapOf("gold" to 44L))))
                .isEqualTo(GuiRules.Unmet("currency", "gold", 45))
            assertThat(GuiRules.firstUnmet(listOf(), b, player(0, mapOf("bass" to 3), mapOf("gold" to 45L)))).isNull()
        }

        @Test
        fun checksComeFirst() {
            val b = behaviour("gold", 25, trade, listOf(), listOf())
            val checks = listOf(GUICheck(CheckType.INVENTORY, null, 2), GUICheck(CheckType.CITEM, "key", 1))
            assertThat(GuiRules.firstUnmet(checks, b, player(1, mapOf(), mapOf())))
                .isEqualTo(GuiRules.Unmet("inventory", null, 2))
            assertThat(GuiRules.firstUnmet(checks, b, player(2, mapOf(), mapOf())))
                .isEqualTo(GuiRules.Unmet("citem", "key", 1))
        }

        @Test
        fun aFreeItemWithoutChecksNeedsNothing() {
            assertThat(GuiRules.firstUnmet(listOf(), GUIItemBehaviour.PLAIN, player(0, mapOf(), mapOf()))).isNull()
        }
    }

    @Nested
    inner class Looks {
        @Test
        fun aTextureUrlBecomesTheSkinValue() {
            val value = GuiRules.skinTexture(" https://textures.minecraft.net/texture/abc ")
            val json = String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8)
            assertThat(json).isEqualTo("{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/abc\"}}}")
        }

        @Test
        fun aBase64ValueIsKept() {
            assertThat(GuiRules.skinTexture("eyJ0ZXh0dXJlcyI6e319")).isEqualTo("eyJ0ZXh0dXJlcyI6e319")
        }

        @Test
        fun aHeadIsAPlayerNameOrATexture() {
            assertThat(GuiRules.headSkin(" HektorTM ")).isEqualTo(GuiRules.Owner("HektorTM"))
            assertThat(GuiRules.headSkin("Notch_2")).isEqualTo(GuiRules.Owner("Notch_2"))
            assertThat(GuiRules.headSkin("https://textures.minecraft.net/texture/abc"))
                .isEqualTo(GuiRules.Texture(GuiRules.skinTexture("https://textures.minecraft.net/texture/abc")))
            assertThat(GuiRules.headSkin("eyJ0ZXh0dXJlcyI6e319")).isEqualTo(GuiRules.Texture("eyJ0ZXh0dXJlcyI6e319"))
            assertThat(GuiRules.headSkin("  ")).isNull()
            assertThat(GuiRules.headSkin(null)).isNull()
        }

        @Test
        fun anUnfilledPlaceholderIsNotAName() {
            // {player_name} with no player stays as written: braces, so a texture value (shows no skin), not a lookup.
            assertThat(GuiRules.headSkin("{player_name}")).isInstanceOf(GuiRules.Texture::class.java)
        }

        private val formats = GuiRules.PriceFormats(
            "Cost: %amount% %currency%", "Cost (short): %amount% %currency%", "Price:", "+ %entry%", "- %entry%", "You get:", "> %entry%")

        /** Custom items are listed by name; one without a name by its id. */
        private val names = UnaryOperator<String> { id -> if (id == "bass") "Fresh Bass" else id }

        /** Currencies are listed by name too; one without a name by its id. */
        private val currencies = UnaryOperator<String> { id -> if (id == "silver") "Silver Coins" else id }
        private val rich = player(0, mapOf("bass" to 3), mapOf("gold" to 100L))

        private val shownTrade = GUIItemBehaviour.Trade(
            listOf(GUIItemBehaviour.Entry("citem", "bass", 3), GUIItemBehaviour.Entry("currency", "gold", 20)), listOf(), true)

        @Test
        fun whatTheTradeGivesIsAddedWhenShown() {
            val give = listOf(GUIItemBehaviour.Entry("citem", "stew", 1), GUIItemBehaviour.Entry("currency", "gems", 5))
            val shown = behaviour(null, 0, GUIItemBehaviour.Trade(shownTrade.take, give, true, true), listOf(), listOf())
            assertThat(GuiRules.loreWithPrice(listOf("Stew"), shown, formats, rich, names, currencies))
                .containsExactly("Stew", "", "Price:", "+ 3× Fresh Bass", "+ 20 gold", "You get:", "> 1× stew", "> 5 gems")
            // Shown on its own, without the price.
            val only = behaviour(null, 0, GUIItemBehaviour.Trade(shownTrade.take, give, false, true), listOf(), listOf())
            assertThat(GuiRules.loreWithPrice(listOf(), only, formats, rich, names, currencies)).containsExactly("You get:", "> 1× stew", "> 5 gems")
            val hidden = behaviour(null, 0, GUIItemBehaviour.Trade(shownTrade.take, give, false, false), listOf(), listOf())
            assertThat(GuiRules.loreWithPrice(listOf("Stew"), hidden, formats, rich, names, currencies)).containsExactly("Stew")
        }

        @Test
        fun aCurrencyIsListedByItsNameNotItsId() {
            val trade = GUIItemBehaviour.Trade(
                listOf(GUIItemBehaviour.Entry("currency", "silver", 5)),
                listOf(GUIItemBehaviour.Entry("currency", "silver", 2)), true, true)
            val shown = behaviour("silver", 25, trade, listOf(), listOf())
            assertThat(GuiRules.loreWithPrice(listOf(), shown, formats, rich, names, currencies))
                .anyMatch { line -> line.endsWith("25 Silver Coins") }
                .anyMatch { line -> line.endsWith("5 Silver Coins") }
                .anyMatch { line -> line.endsWith("2 Silver Coins") }
                .noneMatch { line -> line.contains("silver") }
        }

        @Test
        fun theCostLineIsAddedOnlyWhenShown() {
            val shown = behaviour("gold", 25, GUIItemBehaviour.Trade.NONE, listOf(), listOf())
            assertThat(GuiRules.loreWithPrice(listOf("Fresh fish"), shown, formats, rich, names, currencies)).containsExactly("Fresh fish", "", "Cost: 25 gold")
            assertThat(GuiRules.loreWithPrice(listOf(), shown, formats, rich, names, currencies)).containsExactly("Cost: 25 gold")
            assertThat(GuiRules.loreWithPrice(listOf("x"), GUIItemBehaviour.PLAIN, formats, rich, names, currencies)).containsExactly("x")
        }

        @Test
        fun theCostLineSaysWhenThePlayerCantPay() {
            val shown = behaviour("gold", 25, GUIItemBehaviour.Trade.NONE, listOf(), listOf())
            assertThat(GuiRules.loreWithPrice(listOf(), shown, formats, player(0, mapOf(), mapOf("gold" to 24L)), names, currencies))
                .containsExactly("Cost (short): 25 gold")
        }

        @Test
        fun theTradePriceIsAddedWhenShown() {
            val both = behaviour("gold", 25, shownTrade, listOf(), listOf())
            assertThat(GuiRules.loreWithPrice(listOf("Stew"), both, formats, rich, names, currencies))
                .containsExactly("Stew", "", "Cost: 25 gold", "Price:", "+ 3× Fresh Bass", "+ 20 gold")
            val hidden = behaviour(null, 0, GUIItemBehaviour.Trade(shownTrade.take, listOf(), false), listOf(), listOf())
            assertThat(GuiRules.loreWithPrice(listOf("Stew"), hidden, formats, rich, names, currencies)).containsExactly("Stew")
        }

        @Test
        fun eachPriceEntrySaysWhetherThePlayerHasIt() {
            val trade = behaviour(null, 0, shownTrade, listOf(), listOf())
            assertThat(GuiRules.loreWithPrice(listOf(), trade, formats, player(0, mapOf("bass" to 2), mapOf("gold" to 20L)), names, currencies))
                .containsExactly("Price:", "- 3× Fresh Bass", "+ 20 gold")
        }

        @Test
        fun aCurrencyChargedTwiceNeedsTheTotal() {
            // Cost 25 + trade 20: with 30 gold neither line is payable, as the click would be refused.
            val both = behaviour("gold", 25, shownTrade, listOf(), listOf())
            assertThat(GuiRules.loreWithPrice(listOf(), both, formats, player(0, mapOf("bass" to 3), mapOf("gold" to 30L)), names, currencies))
                .containsExactly("Cost (short): 25 gold", "Price:", "+ 3× Fresh Bass", "- 20 gold")
        }

        @Test
        fun aCustomItemsLoreIsItsTheConfigsOrBoth() {
            val item = listOf("Caught at dawn")
            val config = listOf("Click to buy")
            assertThat(GuiRules.citemLore(item, config, "citem")).containsExactly("Caught at dawn")
            assertThat(GuiRules.citemLore(item, config, "config")).containsExactly("Click to buy")
            assertThat(GuiRules.citemLore(item, config, "both")).containsExactly("Caught at dawn", "Click to buy")
        }

        @Test
        fun aCustomItemKeepsItsNameUnlessSetOtherwise() {
            assertThat(GuiRules.citemName("Bass", "Fresh bass", true)).isEqualTo("Bass")
            assertThat(GuiRules.citemName("Bass", "Fresh bass", false)).isEqualTo("Fresh bass")
            assertThat(GuiRules.citemName("Bass", " ", false)).isEqualTo("Bass") // no config name to use
        }
    }

    @Nested
    inner class Keys {
        @Test
        fun hideOrHiddenHidesTheTooltip() {
            assertThat(GuiRules.hidesTooltip("hide")).isTrue()
            assertThat(GuiRules.hidesTooltip("Hidden")).isTrue()
            assertThat(GuiRules.hidesTooltip("tooltip/gold")).isFalse()
            assertThat(GuiRules.hidesTooltip(null)).isFalse()
        }

        @Test
        fun bareKeysUseTheDefaultNamespace() {
            assertThat(GuiRules.resourceKey("gui/coin", "wos")).isEqualTo(GuiRules.Key("wos", "gui/coin"))
            assertThat(GuiRules.resourceKey("  Gold ", "minecraft")).isEqualTo(GuiRules.Key("minecraft", "gold"))
        }

        @Test
        fun keepsAWrittenNamespace() {
            assertThat(GuiRules.resourceKey("wos:tooltip/gold", "minecraft")).isEqualTo(GuiRules.Key("wos", "tooltip/gold"))
        }

        @Test
        fun rejectsBlankAndInvalidKeys() {
            assertThat(GuiRules.resourceKey(null, "wos")).isNull()
            assertThat(GuiRules.resourceKey(" ", "wos")).isNull()
            assertThat(GuiRules.resourceKey("{stats.amount:kills}", "wos")).isNull() // an unfilled placeholder
            assertThat(GuiRules.resourceKey("two words", "wos")).isNull()
        }
    }
}
