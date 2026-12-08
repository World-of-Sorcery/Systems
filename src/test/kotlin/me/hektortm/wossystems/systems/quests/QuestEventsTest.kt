package me.hektortm.wossystems.systems.quests

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Unit tests for [QuestEvents]: which reported events count for a node. */
class QuestEventsTest {

    @Test
    fun theReportedListMatchesThePortalCatalog() {
        // The same list as AdminPortal/src/modules/quest_builder/quest-events.test.ts.
        assertThat(QuestEvents.REPORTED).containsExactly(
            "npc.right_click", "dialog.finished", "dialog.answer_picked", "interaction.triggered",
            "region.entered", "region.left", "citem.obtained", "citem.used", "gui.slot_clicked", "stat.reached",
            "currency.balance_reached", "currency.earned", "unlockable.unlocked", "fishing.caught",
            "crecipe.crafted", "cscreen.opened", "cscreen.button_clicked", "loottable.opened",
            "cooldown.started", "cooldown.expired", "cosmetic.obtained", "cosmetic.equipped",
            "mail.claimed", "quest.completed", "quest.failed")
    }

    @Test
    fun craftingCountsTheItemsMade() {
        val params = mapOf("crecipe" to "bread")
        assertThat(QuestEvents.progress("crecipe", "crafted", params, "crecipe", "crafted", mapOf("crecipe" to "bread", "amount" to "4"))).isEqualTo(4)
        assertThat(QuestEvents.progress("crecipe", "crafted", params, "crecipe", "crafted", mapOf("crecipe" to "cake", "amount" to "4"))).isZero()
        assertThat(QuestEvents.target("crecipe", "crafted", params, 8)).isEqualTo(8)
    }

    @Test
    fun aScreenButtonMatchesItsScreenAndId() {
        val params = mapOf("cscreen" to "shop", "button" to "2")
        assertThat(QuestEvents.progress("cscreen", "button_clicked", params, "cscreen", "button_clicked", mapOf("cscreen" to "shop", "button" to "2"))).isEqualTo(1)
        assertThat(QuestEvents.progress("cscreen", "button_clicked", params, "cscreen", "button_clicked", mapOf("cscreen" to "shop", "button" to "3"))).isZero()
    }

    @Test
    fun matchesSourceEntryAndEveryGivenParameter() {
        val params = mapOf("dialog" to "intro", "answer" to "")
        assertThat(QuestEvents.progress("dialog", "finished", params, "dialog", "finished", mapOf("dialog" to "Intro"))).isEqualTo(1)
        assertThat(QuestEvents.progress("dialog", "finished", params, "dialog", "finished", mapOf("dialog" to "other"))).isZero()
        assertThat(QuestEvents.progress("dialog", "finished", params, "dialog", "answer_picked", mapOf("dialog" to "intro"))).isZero()
        assertThat(QuestEvents.progress("npc", "right_click", mapOf("npc" to "7", "npc_name" to "Old Mage"),
            "npc", "right_click", mapOf("npc" to "7"))).isEqualTo(1)
    }

    @Test
    fun reachesAreAtLeast() {
        val params = mapOf("stat" to "cooking", "value" to "10")
        assertThat(QuestEvents.progress("stat", "reached", params, "stat", "reached", mapOf("stat" to "cooking", "value" to "12"))).isEqualTo(1)
        assertThat(QuestEvents.progress("stat", "reached", params, "stat", "reached", mapOf("stat" to "cooking", "value" to "9"))).isZero()
    }

    @Test
    fun earnedAddsUpTheAmounts() {
        val params = mapOf("currency" to "gold", "amount" to "100")
        assertThat(QuestEvents.progress("currency", "earned", params, "currency", "earned", mapOf("currency" to "gold", "amount" to "30"))).isEqualTo(30)
        assertThat(QuestEvents.target("currency", "earned", params, 1)).isEqualTo(100)
        assertThat(QuestEvents.target("fishing", "caught", mapOf(), 5)).isEqualTo(5)
    }
}
