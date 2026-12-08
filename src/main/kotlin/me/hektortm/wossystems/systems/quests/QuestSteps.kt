package me.hektortm.wossystems.systems.quests

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.quests.model.QuestDef
import me.hektortm.wossystems.systems.quests.model.QuestNode
import me.hektortm.wossystems.util.Operations
import org.bukkit.entity.Player
import java.util.ArrayDeque
import kotlin.math.abs

/**
 * Walking a run through its graph: what each kind of node does when it is entered,
 * where its exits lead, and leaving a waiting node. Nodes that don't wait run at
 * once; the walk stops where every active node waits, or the run ends.
 */
internal class QuestSteps(private val e: QuestEngine) {

    /** Runs nodes from `nodeId` until every active node waits (or the run ends). */
    fun enter(p: Player, run: QuestRun, def: QuestDef, nodeId: String) {
        val todo = ArrayDeque<String>()
        todo.add(nodeId)
        var steps = 0
        while (!todo.isEmpty() && run.running) {
            if (++steps > QuestRules.STEP_GUARD) {
                e.plugin.logger.warning("[Quests] " + def.id + ": more than " + QuestRules.STEP_GUARD + " steps at once, stopped at " + todo.peek())
                break
            }
            val id = todo.poll()
            val n = def.node(id)
            if (n == null) {
                e.finish(p, run, def, null)
                return
            }
            e.debug(p, "→ " + n.kind + " " + id)
            if (!step(p, run, def, n, todo)) return
        }
        e.saves.save(p.uniqueId, run)
        e.refresh(p)
    }

    /** Leaves a waiting node through an exit (an event, a click, the clock). */
    fun leave(p: Player, run: QuestRun, node: String, handle: String) {
        val def = e.defOf(run)
        if (def == null || !run.running) return
        run.active.remove(node)
        run.reset(node)
        val next = def.next(node, handle)
        if (next == null) e.finish(p, run, def, null)
        else enter(p, run, def, next)
    }

    /** Runs commands as the quest; in a sequence, custom items given by them are remembered (taken back on cancel / fail). */
    fun runCommands(p: Player, run: QuestRun, def: QuestDef, commands: List<String>, detail: String, remember: Boolean) {
        if (commands.isEmpty()) return
        if (remember && run.sequence) for (c in commands) recordGiven(run, c)
        e.plugin.actionHandler.executeActions(p, commands, ActionHandler.SourceType.QUEST, def.id, anchorKey(run), detail)
    }

    /** One node; false when the run ended here. */
    private fun step(p: Player, run: QuestRun, def: QuestDef, n: QuestNode, todo: ArrayDeque<String>): Boolean =
        when (n.kind) {
            "start", "do", "score" -> {
                if (n.isKind("do")) runCommands(p, run, def, n.strings("commands"), n.id, true)
                if (n.isKind("score")) score(p, run, def, n.integer("amount", 0))
                follow(p, run, def, n.id, "next", todo)
            }
            "checkpoint" -> {
                run.passCheckpoint(n.id)
                e.debug(p, "checkpoint " + n.id)
                follow(p, run, def, n.id, "next", todo)
            }
            "check" -> follow(p, run, def, n.id, if (check(p, n)) "yes" else "no", todo)
            "split" -> {
                for (edge in def.exitsOf(n.id)) todo.add(edge.target)
                true
            }
            "join" -> {
                val arrived = run.addCount(n.id, 1)
                when {
                    !QuestRules.joinReady(n.str("mode"), arrived, def.inbound(n.id)) -> true
                    "any" == n.str("mode") && arrived > 1 -> true
                    else -> follow(p, run, def, n.id, "next", todo)
                }
            }
            "wait", "wait_for", "click" -> {
                run.active.add(n.id)
                run.reset(n.id)
                if (n.isKind("wait_for") && waitForAlreadyMet(p, n)) {
                    run.active.remove(n.id)
                    follow(p, run, def, n.id, "next", todo)
                } else {
                    true
                }
            }
            "run_sequence" -> runSequence(p, run, def, n, todo)
            "end" -> {
                e.finish(p, run, def, n)
                false
            }
            else -> {
                e.plugin.logger.warning("[Quests] " + def.id + ": unknown node kind '" + n.kind + "'")
                follow(p, run, def, n.id, "next", todo)
            }
        }

    /** Queues where an exit leads; an exit that leads nowhere ends the run as failed. */
    private fun follow(p: Player, run: QuestRun, def: QuestDef, node: String, handle: String, todo: ArrayDeque<String>): Boolean {
        val next = def.next(node, handle)
        if (next == null) {
            e.finish(p, run, def, null)
            return false
        }
        todo.add(next)
        return true
    }

    private fun check(p: Player, n: QuestNode): Boolean {
        val conds = QuestDef.conditions(Json.array(n.data, "conditions"))
        val handler = e.plugin.conditionHandler
        if ("one" == n.str("match")) return conds.any { handler.evaluate(p, it, null) }
        return handler.checkConditions(p, conds, null)
    }

    private fun score(p: Player, run: QuestRun, def: QuestDef, amount: Int) {
        run.addScore(amount)
        if ("stat" == def.scoreMode() && def.scoreStat().isNotEmpty() && amount != 0) {
            e.plugin.statsManager.modifyStat(p.uniqueId, def.scoreStat(), abs(amount).toLong(), if (amount > 0) Operations.GIVE else Operations.TAKE)
        }
    }

    /** "Reaches" events may already be true when the node is entered. */
    private fun waitForAlreadyMet(p: Player, n: QuestNode): Boolean {
        val ev = n.`object`("event")
        val source = Json.str(ev, "source", "")
        val entry = Json.str(ev, "entry", "")
        val params = QuestEvents.params(ev)
        val now: Map<String, String> = when ("$source.$entry") {
            "stat.reached" -> {
                val stat = params["stat"] ?: ""
                mapOf("stat" to stat, "value" to e.plugin.statsManager.getPlayerStat(p.uniqueId, stat).toString())
            }
            "currency.balance_reached" -> {
                val cur = params["currency"] ?: ""
                mapOf("currency" to cur, "amount" to e.plugin.ecoManager.getCurrencyBalance(p.uniqueId, cur).toString())
            }
            else -> return false
        }
        return QuestEvents.progress(source, entry, params, source, entry, now) > 0
    }

    /** A quest's Run sequence node: the sequence starts, the quest waits here until it ends. */
    private fun runSequence(p: Player, run: QuestRun, def: QuestDef, n: QuestNode, todo: ArrayDeque<String>): Boolean {
        val seq = n.str("sequence")
        val child = e.store.latest(seq)
        val childStart = child?.start()
        if (child == null || !child.sequence || childStart == null || e.runningSequence(p) != null) {
            Utils.error(p, "quests", if (child == null) "error.unknown" else "error.busy", "%quest%", seq)
            return follow(p, run, def, n.id, "fail", todo)
        }
        run.active.add(n.id)
        val childRun = QuestRun(seq, child.version, child.type)
        childRun.parent(def.id, n.id)
        e.runsOf(p)[seq] = childRun
        e.saves.save(p.uniqueId, run)
        enter(p, childRun, child, childStart.id)
        return true
    }

    companion object {
        private val SLASH = Regex("^/")
        private val SPACES = Regex("\\s+")

        /** "cgive @p oil 2" / "citem give @p oil 2" → oil × 2. */
        fun recordGiven(run: QuestRun, command: String) {
            val w = command.trim().replaceFirst(SLASH, "").split(SPACES)
            val (id, amount) = when {
                w.size >= 3 && w[0].equals("cgive", ignoreCase = true) -> w[2] to w.getOrElse(3) { "1" }
                w.size >= 4 && w[0].equals("citem", ignoreCase = true) && w[1].equals("give", ignoreCase = true) -> w[3] to w.getOrElse(4) { "1" }
                else -> return
            }
            if (id.contains("{")) return
            run.given.merge(id, maxOf(1, amount.toIntOrNull() ?: 1), Integer::sum)
        }

        fun anchorKey(run: QuestRun): InteractionKey? = run.anchor?.let { InteractionKey(it) }
    }
}
