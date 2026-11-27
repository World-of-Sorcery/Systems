package me.hektortm.wossystems.systems.quests

import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.quests.model.QuestDef
import me.hektortm.wossystems.systems.quests.model.QuestNode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.entity.Player

/**
 * Clicks on things that run an interaction (a bound block, an NPC, a placed
 * custom item) while a quest or sequence waits on them: the step's checks
 * (where, holding what), taking the item, counting clicks, wrong clicks and
 * failure rules. A click a run takes does not run the interaction's own actions.
 */
class QuestClicks internal constructor(private val e: QuestEngine) {

    @get:JvmName("menu") val menu = RecipeMenu(e)

    /**
     * A player clicked something running `interactionId` at `key`.
     * True when a quest / sequence took the click or the recipe menu opened.
     */
    fun click(p: Player, interactionId: String?, key: InteractionKey?): Boolean {
        if (interactionId == null) return false
        val k = key?.key
        val runs = ArrayList(e.runsOf(p).values)
        runs.sortBy { !it.sequence } // the sequence first: it owns its targets
        for (run in runs) {
            val def = e.defOf(run)
            if (def == null || !run.running) continue
            val accepting = accepting(run, def, interactionId, k)
            if (accepting != null) {
                accept(p, run, def, accepting, k)
                return true
            }
            if (run.sequence && isWrongClick(run, def, interactionId, k)) {
                wrong(p, run, def, interactionId, k, "hint.wrong", "%target%", QuestRules.pretty(nextTarget(run, def)))
                return true
            }
        }
        return e.runningSequence(p) == null && menu.open(p, interactionId, k)
    }

    private fun accepting(run: QuestRun, def: QuestDef, interactionId: String, k: String?): QuestNode? {
        for (id in run.active) {
            val n = def.node(id)
            if (n != null && n.isKind("click") && interactionId == n.str("target") && anchorAllows(run, n, k)) return n
        }
        return null
    }

    private fun accept(p: Player, run: QuestRun, def: QuestDef, n: QuestNode, k: String?) {
        if (!holdingOk(p, run, def, n, k)) return
        if (n.flag("anchor", true) && run.anchor == null && k != null) run.anchor = k
        run.overshoot = null
        val at = where(p, k)
        e.visuals.effect(p, at, true, sound(def, n, true), particles(def, n))
        val done = run.addCount(n.id, 1)
        val clicks = maxOf(1, n.integer("clicks", 1))
        e.debug(p, "click " + n.str("target") + " " + done + "/" + clicks)
        if (done < clicks) {
            e.saves.save(p.uniqueId, run)
            e.refresh(p)
            return
        }
        if (QuestRules.overshootFails(n)) run.overshoot = n.id
        if (n.`object`("display").entrySet().isNotEmpty()) run.displays.add(n.id)
        e.steps.leave(p, run, n.id, "done")
    }

    /** The step's "holding": checked, and taken when it says so. False (a wrong click) when the hand is wrong. */
    private fun holdingOk(p: Player, run: QuestRun, def: QuestDef, n: QuestNode, k: String?): Boolean {
        val h = n.`object`("holding")
        val citem = Json.str(h, "citem", "")
        val material = Json.str(h, "material", "")
        if (citem.isEmpty() && material.isEmpty()) return true
        val amount = maxOf(1, Json.integer(h, "amount", 1))
        val hand = p.inventory.itemInMainHand
        val right = if (citem.isEmpty()) {
            hand.type == Material.matchMaterial(material) && CitemManager.citemIdOf(hand) == null
        } else {
            citem == CitemManager.citemIdOf(hand)
        }
        if (!right || hand.amount < amount) {
            val what = citem.ifEmpty { material }
            wrong(p, run, def, n.str("target"), k, "hint.holding", "%amount%", amount.toString(), "%item%", QuestRules.pretty(what))
            return false
        }
        if (Json.bool(h, "take", false)) {
            hand.amount = hand.amount - amount
            p.inventory.setItemInMainHand(if (hand.amount <= 0) null else hand)
            if (citem.isNotEmpty()) run.taken.merge(citem, amount, Integer::sum)
        }
        return true
    }

    /** A wrong click: a hint, the wrong effect, and the failure rules that count wrong clicks. */
    private fun wrong(p: Player, run: QuestRun, def: QuestDef, interactionId: String, k: String?, hint: String, vararg replace: String) {
        e.visuals.effect(p, where(p, k), false, def.theme("wrong_sound"), "")
        hint(p, hint, *replace)
        val overshoot = run.overshoot
        if (overshoot != null) {
            val o = def.node(overshoot)
            if (o != null && interactionId == o.str("target")) {
                fail(p, run, o, "error.overshoot")
                return
            }
        }
        for (id in ArrayList(run.active)) {
            val n = def.node(id)
            if (n != null && n.isKind("click") && QuestRules.tooManyWrong(n, run.addWrong(id))) {
                fail(p, run, n, "error.wrong-clicks")
                return
            }
        }
        e.saves.save(p.uniqueId, run)
    }

    /** A failure rule hit: the run goes on through that step's "failed" exit (none connected: it fails). */
    internal fun fail(p: Player, run: QuestRun, n: QuestNode, message: String) {
        hint(p, message)
        e.debug(p, "failed at " + n.id + " (" + message + ")")
        run.active.clear()
        run.overshoot = null
        e.steps.leave(p, run, n.id, "failed")
    }

    private fun hint(p: Player, key: String, vararg replace: String) {
        var text = e.plugin.langManager.getMessage("quests", key)
        var i = 0
        while (i + 1 < replace.size) {
            text = text.replace(replace[i], replace[i + 1])
            i += 2
        }
        p.sendActionBar(legacyComponent(text))
    }

    private companion object {
        /** A step "at the anchor" only counts at the block / NPC the sequence started on. */
        fun anchorAllows(run: QuestRun, n: QuestNode, k: String?): Boolean {
            val anchor = run.anchor
            if (!n.flag("anchor", true) || anchor == null) return true
            return anchor == k
        }

        /**
         * A click on one of the sequence's targets it does not want now. A click on
         * another block of the anchor's kind (somebody else's stove) is no business
         * of this sequence.
         */
        fun isWrongClick(run: QuestRun, def: QuestDef, interactionId: String, k: String?): Boolean {
            if (!def.clickTargets().contains(interactionId)) return false
            val anchored = def.nodes.values.any { it.isKind("click") && interactionId == it.str("target") && it.flag("anchor", true) }
            return !anchored || run.anchor == null || run.anchor == k
        }

        fun nextTarget(run: QuestRun, def: QuestDef): String {
            for (id in run.active) {
                val n = def.node(id)
                if (n != null && n.isKind("click")) return n.str("target")
            }
            return ""
        }

        fun where(p: Player, k: String?): Location = QuestPlaces.ofKey(k) ?: p.location.block.location

        fun sound(def: QuestDef, n: QuestNode, right: Boolean): String {
            val own = Json.str(n.`object`("effects"), "sound", "")
            if (own.isNotEmpty()) return own
            return def.theme(if (right) "click_sound" else "wrong_sound")
        }

        fun particles(def: QuestDef, n: QuestNode): String {
            val fx = n.`object`("effects")
            if (Json.bool(fx, "off", false)) return "none"
            val own = Json.str(fx, "particles", "")
            return own.ifEmpty { def.theme("particles") }
        }
    }
}
