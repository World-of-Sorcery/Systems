package me.hektortm.wossystems.systems.quests

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json

/**
 * The events a Wait for node can wait for, and whether a reported event counts
 * for a node. Each system reports what happened (`source.entry` plus
 * facts named like the catalog's parameters); a node's parameters must match.
 *
 * [REPORTED] is what this plugin reports. The portal's event catalog
 * (`AdminPortal/src/modules/quest_builder/quest-events.ts`) must offer
 * exactly these; both test files hold the list.
 */
object QuestEvents {

    val REPORTED: List<String> = listOf(
        "npc.right_click",
        "dialog.finished", "dialog.answer_picked",
        "interaction.triggered",
        "region.entered", "region.left",
        "citem.obtained", "citem.used",
        "gui.slot_clicked",
        "stat.reached",
        "currency.balance_reached", "currency.earned",
        "unlockable.unlocked",
        "fishing.caught",
        "crecipe.crafted",
        "cscreen.opened", "cscreen.button_clicked",
        "loottable.opened",
        "cooldown.started", "cooldown.expired",
        "cosmetic.obtained", "cosmetic.equipped",
        "mail.claimed",
        "quest.completed", "quest.failed",
    )

    /** Parameters that only label the node in the portal. */
    private val LABELS = listOf("npc_name")

    /**
     * How far an event moves a node waiting for `source.entry` with these
     * parameters: 0 when it doesn't match, the amount earned for
     * `currency.earned`, the items made for `crecipe.crafted`
     * (so a node's count is a number of items), else 1.
     */
    fun progress(
        source: String, entry: String, params: Map<String, String?>,
        eventSource: String, eventEntry: String, facts: Map<String, String?>,
    ): Long {
        if (source != eventSource || entry != eventEntry) return 0
        val event = "$source.$entry"
        for ((key, value) in params) {
            val want = value?.trim() ?: ""
            if (want.isEmpty() || LABELS.contains(key) || isTotal(event, key)) continue
            if (!matches(event, key, want, facts[key])) return 0
        }
        if ("currency.earned" == event) return maxOf(0L, number(facts["amount"]))
        if ("crecipe.crafted" == event) return maxOf(1L, number(facts["amount"]))
        return 1
    }

    /** How much a node needs: the amount for `currency.earned`, else its count. */
    fun target(source: String, entry: String, params: Map<String, String?>, count: Int): Long {
        if ("currency.earned" == "$source.$entry") return maxOf(1L, number(params["amount"]))
        return maxOf(1, count).toLong()
    }

    /** A Wait for node's event parameters (a value that is not plain text reads as empty). */
    fun params(event: JsonObject): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((k, v) in Json.`object`(event, "params").entrySet()) {
            out[k] = if (v.isJsonPrimitive) v.asString else ""
        }
        return out
    }

    private fun matches(event: String, key: String, want: String, have: String?): Boolean {
        if (have == null) return false
        if (isThreshold(event, key)) return number(have) >= number(want)
        return want.equals(have.trim(), ignoreCase = true)
    }

    /** "reaches" parameters compare at least, not equal. */
    private fun isThreshold(event: String, key: String): Boolean =
        ("stat.reached" == event && "value" == key) || ("currency.balance_reached" == event && "amount" == key)

    /** An earned amount is the total to reach (see [target]), not something each event must match. */
    private fun isTotal(event: String, key: String): Boolean = "currency.earned" == event && "amount" == key

    private fun number(s: String?): Long =
        try {
            s?.trim()?.toLong() ?: 0
        } catch (e: NumberFormatException) {
            0
        }
}
