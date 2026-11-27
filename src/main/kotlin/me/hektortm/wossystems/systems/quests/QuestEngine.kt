package me.hektortm.wossystems.systems.quests

import com.google.gson.JsonObject
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.quests.model.QuestDef
import me.hektortm.wossystems.systems.quests.model.QuestNode
import me.hektortm.wossystems.util.Operations
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.entity.Player
import java.util.ArrayDeque
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Runs quests and sequences (spec 2026-10-15-quest-builder-sequences-design §4).
 * A run walks its published version's graph: nodes that don't wait run at
 * once, nodes that wait (Wait for, Click, Wait, Join, Run sequence) stay
 * active until an event, a click or the clock moves them on. Runs are saved
 * per player through the API and resumed after a logout.
 */
class QuestEngine(internal val plugin: WoSSystems, internal val hub: DAOHub) {

    /** Why a start was refused (or that it worked). */
    enum class Start { STARTED, UNKNOWN, ACTIVE, DONE, COOLDOWN, CONDITIONS, BUSY }

    internal val store: QuestStore = hub.questStore
    private val writer: ApiWriter = store.writer
    internal val places = QuestPlaces(hub)
    internal val visuals = QuestVisuals(plugin, hub)
    @get:JvmName("clicks") val clicks = QuestClicks(this)
    private val tracker = QuestTracker(this)

    /** Player → quest / sequence id → run. */
    private val runs: MutableMap<UUID, MutableMap<String, QuestRun>> = ConcurrentHashMap()

    /** Runs stepping on from a checkpoint right now: failing again before the player does anything fails for real (no endless loop). */
    private val rewinding: MutableSet<QuestRun> = Collections.newSetFromMap(IdentityHashMap())

    init {
        QuestHooks.install(plugin, this)
    }

    /** Starts the clock (waits, time limits) and the visuals' refresh. */
    fun startTasks() {
        Bukkit.getScheduler().runTaskTimer(plugin, Runnable { tick() }, 5L, TICK_MS / 50)
        Bukkit.getScheduler().runTaskTimer(plugin, Runnable { refreshAll() }, 20L, 20L)
    }

    fun shutdown() {
        for (p in Bukkit.getOnlinePlayers()) tracker.clear(p)
        visuals.shutdown()
        QuestHooks.install(plugin, null)
    }

    // ── runs ──

    fun runsOf(p: Player): MutableMap<String, QuestRun> = runs.computeIfAbsent(p.uniqueId) { LinkedHashMap() }

    fun runningSequence(p: Player): QuestRun? = runsOf(p).values.firstOrNull { it.sequence && it.running }

    internal fun defOf(r: QuestRun): QuestDef? = store.version(r.questId, r.version)

    fun title(id: String): String = store.title(id)

    /** The player's saved runs, after login: older versions are fetched off the main thread. */
    fun load(p: Player) {
        val s = hub.sessions.get(p.uniqueId) ?: return
        val saved = ArrayList<QuestRun>()
        for (row in s.quests.values) {
            val r = QuestRun.fromJson(Json.`object`(row, "run"))
            if (r != null && r.running) saved.add(r)
        }
        if (saved.isEmpty()) return
        Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
            for (r in saved) store.fetch(r.questId, r.version)
            Bukkit.getScheduler().runTask(plugin, Runnable {
                if (!p.isOnline) return@Runnable
                val mine = runsOf(p)
                for (r in saved) {
                    if (defOf(r) != null) mine[r.questId] = r
                    else plugin.logger.warning("[Quests] " + p.name + ": " + r.questId + " v" + r.version + " is gone, its run is dropped")
                }
                refresh(p)
            })
        })
    }

    /** Logout: the runs are saved as they are (waiting paused), visuals go. */
    fun unload(p: Player) {
        val mine = runs.remove(p.uniqueId)
        // Already saved when another server took the player over (they are frozen here now).
        val saved = hub.sessions.wasLeavingSaved(p.uniqueId)
        if (mine != null && !saved) mine.values.forEach { save(p.uniqueId, it) }
        visuals.clearAll(p)
        tracker.clear(p)
    }

    /**
     * The player's test progress was reset and their session reloaded (main thread): the runs
     * held here are the deleted ones, so they are dropped WITHOUT saving (a save would write the
     * deleted rows back), visuals and tracker go, and the runs are loaded again from the fresh
     * session (after a reset: none).
     */
    fun resetRuns(p: Player) {
        val dropped = runs.remove(p.uniqueId)
        if (dropped != null) rewinding.removeAll(dropped.values)
        visuals.clearAll(p)
        tracker.clear(p)
        load(p)
    }

    /**
     * Hand-off to another server while the player is still connected here: saves the runs as
     * [unload] would, but keeps them and the visuals (the switch may still fail).
     */
    fun saveForLeaving(uuid: UUID) {
        runs[uuid]?.values?.forEach { save(uuid, it) }
    }

    // ── starting ──

    fun start(p: Player, id: String, anchor: String?): Start {
        val def = store.latest(id)
        val start = def?.start() ?: return Start.UNKNOWN
        val existing = runsOf(p)[id]
        if (existing != null && existing.running) return Start.ACTIVE
        if (def.sequence && runningSequence(p) != null) return Start.BUSY
        if (!def.sequence && !def.repeatable() && completed(p, id)) return Start.DONE
        if (def.cooldown().isNotEmpty() && plugin.conditionHandler.isCooldownActive(p, def.cooldown())) return Start.COOLDOWN
        if (!startConditionsPass(p, def)) return Start.CONDITIONS
        val run = QuestRun(id, def.version, def.type)
        run.anchor = anchor
        runsOf(p)[id] = run
        if (!def.sequence) Utils.info(p, "quests", "started", "%quest%", title(id))
        debug(p, "start " + id + " v" + def.version)
        enter(p, run, def, start.id)
        return Start.STARTED
    }

    fun startConditionsPass(p: Player, def: QuestDef): Boolean {
        val conds = def.startConditions()
        if (conds.isEmpty()) return true
        if (def.startMatchOne()) return conds.any { plugin.conditionHandler.evaluate(p, it, null) }
        return plugin.conditionHandler.checkConditions(p, conds, null)
    }

    private fun completed(p: Player, id: String): Boolean = hub.sessions.get(p.uniqueId)?.completedQuests?.contains(id) == true

    // ── stepping ──

    /** Runs nodes from `nodeId` until every active node waits (or the run ends). */
    internal fun enter(p: Player, run: QuestRun, def: QuestDef, nodeId: String) {
        val todo = ArrayDeque<String>()
        todo.add(nodeId)
        var steps = 0
        while (!todo.isEmpty() && run.running) {
            if (++steps > QuestRules.STEP_GUARD) {
                plugin.logger.warning("[Quests] " + def.id + ": more than " + QuestRules.STEP_GUARD + " steps at once, stopped at " + todo.peek())
                break
            }
            val id = todo.poll()
            val n = def.node(id)
            if (n == null) {
                finish(p, run, def, null)
                return
            }
            debug(p, "→ " + n.kind + " " + id)
            if (!step(p, run, def, n, todo)) return
        }
        save(p.uniqueId, run)
        refresh(p)
    }

    /** One node; false when the run ended here. */
    private fun step(p: Player, run: QuestRun, def: QuestDef, n: QuestNode, todo: ArrayDeque<String>): Boolean {
        when (n.kind) {
            "start", "do", "score" -> {
                if (n.`is`("do")) runCommands(p, run, def, n.strings("commands"), n.id, true)
                if (n.`is`("score")) score(p, run, def, n.integer("amount", 0))
                return follow(p, run, def, n.id, "next", todo)
            }
            "checkpoint" -> {
                run.passCheckpoint(n.id)
                debug(p, "checkpoint " + n.id)
                return follow(p, run, def, n.id, "next", todo)
            }
            "check" -> return follow(p, run, def, n.id, if (check(p, n)) "yes" else "no", todo)
            "split" -> {
                for (e in def.exitsOf(n.id)) todo.add(e.target)
                return true
            }
            "join" -> {
                val arrived = run.addCount(n.id, 1)
                if (!QuestRules.joinReady(n.str("mode"), arrived, def.inbound(n.id))) return true
                if ("any" == n.str("mode") && arrived > 1) return true
                return follow(p, run, def, n.id, "next", todo)
            }
            "wait", "wait_for", "click" -> {
                run.active.add(n.id)
                run.reset(n.id)
                if (n.`is`("wait_for") && waitForAlreadyMet(p, n)) {
                    run.active.remove(n.id)
                    return follow(p, run, def, n.id, "next", todo)
                }
                return true
            }
            "run_sequence" -> return runSequence(p, run, def, n, todo)
            "end" -> {
                finish(p, run, def, n)
                return false
            }
            else -> {
                plugin.logger.warning("[Quests] " + def.id + ": unknown node kind '" + n.kind + "'")
                return follow(p, run, def, n.id, "next", todo)
            }
        }
    }

    /** Queues where an exit leads; an exit that leads nowhere ends the run as failed. */
    private fun follow(p: Player, run: QuestRun, def: QuestDef, node: String, handle: String, todo: ArrayDeque<String>): Boolean {
        val next = def.next(node, handle)
        if (next == null) {
            finish(p, run, def, null)
            return false
        }
        todo.add(next)
        return true
    }

    /** Leaves a waiting node through an exit (an event, a click, the clock). */
    internal fun leave(p: Player, run: QuestRun, node: String, handle: String) {
        val def = defOf(run)
        if (def == null || !run.running) return
        run.active.remove(node)
        run.reset(node)
        val next = def.next(node, handle)
        if (next == null) finish(p, run, def, null)
        else enter(p, run, def, next)
    }

    private fun check(p: Player, n: QuestNode): Boolean {
        val conds = QuestDef.conditions(Json.array(n.data, "conditions"))
        if ("one" == n.str("match")) return conds.any { plugin.conditionHandler.evaluate(p, it, null) }
        return plugin.conditionHandler.checkConditions(p, conds, null)
    }

    private fun score(p: Player, run: QuestRun, def: QuestDef, amount: Int) {
        run.addScore(amount)
        if ("stat" == def.scoreMode() && def.scoreStat().isNotEmpty() && amount != 0) {
            plugin.statsManager.modifyStat(p.uniqueId, def.scoreStat(), abs(amount).toLong(), if (amount > 0) Operations.GIVE else Operations.TAKE)
        }
    }

    /** Runs commands as the quest; in a sequence, custom items given by them are remembered (taken back on cancel / fail). */
    internal fun runCommands(p: Player, run: QuestRun, def: QuestDef, commands: List<String>, detail: String, remember: Boolean) {
        if (commands.isEmpty()) return
        if (remember && run.sequence) for (c in commands) recordGiven(run, c)
        plugin.actionHandler.executeActions(p, commands, ActionHandler.SourceType.QUEST, def.id, anchorKey(run), detail)
    }

    /** "Reaches" events may already be true when the node is entered. */
    private fun waitForAlreadyMet(p: Player, n: QuestNode): Boolean {
        val ev = n.`object`("event")
        val source = Json.str(ev, "source", "")
        val entry = Json.str(ev, "entry", "")
        val params = params(ev)
        if ("stat.reached" == "$source.$entry") {
            val stat = params["stat"] ?: ""
            val v = plugin.statsManager.getPlayerStat(p.uniqueId, stat)
            return QuestEvents.progress(source, entry, params, source, entry, mapOf("stat" to stat, "value" to v.toString())) > 0
        }
        if ("currency.balance_reached" == "$source.$entry") {
            val cur = params["currency"] ?: ""
            val v = plugin.ecoManager.getCurrencyBalance(p.uniqueId, cur)
            return QuestEvents.progress(source, entry, params, source, entry, mapOf("currency" to cur, "amount" to v.toString())) > 0
        }
        return false
    }

    // ── sequences inside quests ──

    private fun runSequence(p: Player, run: QuestRun, def: QuestDef, n: QuestNode, todo: ArrayDeque<String>): Boolean {
        val seq = n.str("sequence")
        val child = store.latest(seq)
        val childStart = child?.start()
        if (child == null || !child.sequence || childStart == null || runningSequence(p) != null) {
            Utils.error(p, "quests", if (child == null) "error.unknown" else "error.busy", "%quest%", seq)
            return follow(p, run, def, n.id, "fail", todo)
        }
        run.active.add(n.id)
        val childRun = QuestRun(seq, child.version, child.type)
        childRun.parent(def.id, n.id)
        runsOf(p)[seq] = childRun
        save(p.uniqueId, run)
        enter(p, childRun, child, childStart.id)
        return true
    }

    // ── ending ──

    /** Ends a run at an End node (null: ended as failed, an exit led nowhere). */
    internal fun finish(p: Player, run: QuestRun, def: QuestDef, end: QuestNode?) {
        if (!run.running) return
        val success = end != null && "fail" != end.str("result")
        if (!success && backToCheckpoint(p, run, def)) return
        val outcome = if (end != null && def.sequence && def.scoreOn()) QuestRules.outcome(end, run.score) else null
        run.active.clear()
        run.status = if (success) "completed" else "failed"
        // First take back what a failed sequence handed out, then the End's own commands (a reward
        // or a consolation, never taken back).
        if (!success && run.sequence) undoGiven(p, run)
        if (end != null) {
            runCommands(p, run, def, end.strings("commands"), end.id, false)
            runCommands(p, run, def, QuestRules.outcomeCommands(end, outcome), end.id + ":" + outcome, false)
        }
        if (def.cooldown().isNotEmpty()) {
            plugin.actionHandler.executeActions(p, listOf("cooldown give @p " + def.cooldown()), ActionHandler.SourceType.QUEST, def.id, null)
        }
        save(p.uniqueId, run)
        if (!run.sequence) recordCompletion(p, def, success, outcome)
        val key = if (run.sequence) (if (success) "sequence.done" else "sequence.failed") else (if (success) "completed" else "failed")
        Utils.info(p, "quests", key, "%quest%", title(def.id), "%outcome%", outcome ?: "")
        debug(p, "end " + def.id + (if (success) " success" else " fail") + (if (outcome == null) "" else " ($outcome)"))
        runsOf(p).remove(def.id)
        refresh(p)
        report(p, "quest", if (success) "completed" else "failed", mapOf("quest" to def.id))
        resumeParent(p, run, success, outcome)
    }

    /**
     * A failure with a checkpoint behind it: undo in game what happened since
     * (items handed out, ingredients taken, score), tell the player and go on
     * from the checkpoint. False when there is none, its tries are used up, or
     * the run failed again before the player did anything after the last rewind.
     */
    private fun backToCheckpoint(p: Player, run: QuestRun, def: QuestDef): Boolean {
        val at = run.checkpoint
        if (at == null || rewinding.contains(run)) return false
        val node = def.node(at.node)
        val next = def.next(at.node, "next")
        if (node == null || next == null) return false
        val r = run.rewind(maxOf(0, node.integer("tries", 0))) ?: return false
        r.takeBack.forEach { (citem, n) -> plugin.citemManager.removeCitem(p, citem, n) }
        r.giveBack.forEach { (citem, n) -> plugin.citemManager.addCitem(p, citem, n) }
        if ("stat" == def.scoreMode() && def.scoreStat().isNotEmpty() && r.scoreUndone != 0) {
            val undo = r.scoreUndone
            plugin.statsManager.modifyStat(p.uniqueId, def.scoreStat(), abs(undo).toLong(), if (undo > 0) Operations.TAKE else Operations.GIVE)
        }
        val message = node.str("message")
        if (message.isBlank()) Utils.info(p, "quests", "checkpoint.back", "%quest%", title(def.id))
        else p.sendMessage(legacy(message))
        debug(p, "back to checkpoint " + at.node + " (" + run.rewindsTo(at.node) + "×)")
        rewinding.add(run)
        try {
            enter(p, run, def, next)
        } finally {
            rewinding.remove(run)
        }
        return true
    }

    private fun recordCompletion(p: Player, def: QuestDef, success: Boolean, outcome: String?) {
        val s = hub.sessions.get(p.uniqueId)
        if (s != null && success) s.completedQuests.add(def.id)
        val b = LinkedHashMap(ApiWriter.body("success", success, "version", def.version))
        if (outcome != null) b["outcome"] = outcome
        writer.post(path(p.uniqueId, def.id) + "/completions", b)
    }

    /** A sequence started by a quest ended: the quest goes on through the matching exit. */
    private fun resumeParent(p: Player, child: QuestRun, success: Boolean, outcome: String?) {
        val parentQuest = child.parentQuest ?: return
        val parentNode = child.parentNode ?: return
        val parent = runsOf(p)[parentQuest] ?: return
        val pdef = defOf(parent)
        if (pdef == null || !parent.running) return
        parent.active.remove(parentNode)
        val next = QuestRules.afterSequence(pdef, parentNode, success, outcome)
        if (next == null) finish(p, parent, pdef, null)
        else enter(p, parent, pdef, next)
    }

    /** Cancels a run (a player's /quest cancel or abandon, staff reset): a sequence's items are undone. */
    fun cancel(p: Player, id: String): Boolean {
        val run = runsOf(p)[id]
        if (run == null || !run.running) return false
        if (run.sequence) {
            undoGiven(p, run)
            val def = defOf(run)
            if (def == null || def.returnOnCancel()) {
                run.taken.forEach { (citem, n) -> plugin.citemManager.addCitem(p, citem, n) }
            }
        }
        run.active.clear()
        run.status = "cancelled"
        save(p.uniqueId, run)
        runsOf(p).remove(id)
        refresh(p)
        resumeParent(p, run, false, null)
        return true
    }

    private fun undoGiven(p: Player, run: QuestRun) {
        run.given.forEach { (citem, n) -> plugin.citemManager.removeCitem(p, citem, n) }
        run.given.clear()
    }

    /** Staff: forgets a player's run and completions of a quest (the history in the API stays). */
    fun reset(p: Player, id: String) {
        cancel(p, id)
        hub.sessions.get(p.uniqueId)?.completedQuests?.remove(id)
    }

    // ── events ──

    /** Something happened that Wait for nodes may wait on. */
    fun report(p: Player, source: String, entry: String, facts: Map<String, String?>) {
        for (run in ArrayList(runsOf(p).values)) {
            val def = defOf(run)
            if (def == null || !run.running) continue
            for (node in ArrayList(run.active)) {
                val n = def.node(node)
                if (n == null || !n.`is`("wait_for") || !run.running) continue
                val ev = n.`object`("event")
                val params = params(ev)
                val s = Json.str(ev, "source", "")
                val e = Json.str(ev, "entry", "")
                val step = QuestEvents.progress(s, e, params, source, entry, facts)
                if (step <= 0) continue
                val target = QuestEvents.target(s, e, params, n.integer("count", 1))
                val now = run.addCount(node, minOf(Int.MAX_VALUE.toLong(), step).toInt())
                debug(p, "event " + source + "." + entry + " → " + node + " " + minOf(now.toLong(), target) + "/" + target)
                if (now >= target) {
                    leave(p, run, node, "next")
                } else {
                    save(p.uniqueId, run)
                    refresh(p)
                }
            }
        }
    }

    // ── the clock ──

    private fun tick() {
        for (p in Bukkit.getOnlinePlayers()) {
            for (run in ArrayList(runsOf(p).values)) tickRun(p, run)
        }
    }

    private fun tickRun(p: Player, run: QuestRun) {
        val def = defOf(run)
        if (def == null || !run.running) return
        for (node in ArrayList(run.active)) {
            val n = def.node(node)
            if (n == null || !run.running) continue
            if (n.`is`("wait")) {
                val ticks = QuestRules.durationTicks(n.str("duration"))
                if (run.addElapsed(node, TICK_MS) >= maxOf(1L, ticks) * 50) leave(p, run, node, "next")
            } else if (n.`is`("click") && QuestRules.canFail(n)) {
                if (QuestRules.timedOut(n, run.addElapsed(node, TICK_MS))) clicks.fail(p, run, n, "error.time")
            }
        }
    }

    // ── saving, visuals, debug ──

    internal fun save(uuid: UUID, run: QuestRun) {
        val row = JsonObject()
        row.addProperty("quest_id", run.questId)
        row.addProperty("status", run.status)
        row.addProperty("version", run.version)
        row.add("run", run.toJson())
        hub.sessions.get(uuid)?.quests?.put(run.questId, row)
        writer.put(path(uuid, run.questId), row)
    }

    private fun refreshAll() {
        for (p in Bukkit.getOnlinePlayers()) refresh(p)
    }

    /** Draws the player's holograms, pointers, displays, waypoints and tracker from their runs. */
    internal fun refresh(p: Player) {
        QuestScene.draw(this, p, runsOf(p).values)
        tracker.update(p, runsOf(p).values)
    }

    internal fun debug(p: Player, line: String) {
        if (plugin.debugMode.isOn(p)) plugin.debugMode.tell(p, "§7[Quest] §f$line")
    }

    fun published(): Collection<QuestDef> = store.all()

    companion object {
        internal const val TICK_MS: Long = 250

        /** "cgive @p oil 2" / "citem give @p oil 2" → oil × 2. */
        @JvmStatic
        fun recordGiven(run: QuestRun, command: String) {
            val w = command.trim().replaceFirst(Regex("^/"), "").split(Regex("\\s+"))
            var id: String? = null
            var amount = "1"
            if (w.size >= 3 && w[0].equals("cgive", ignoreCase = true)) {
                id = w[2]
                if (w.size >= 4) amount = w[3]
            } else if (w.size >= 4 && w[0].equals("citem", ignoreCase = true) && w[1].equals("give", ignoreCase = true)) {
                id = w[3]
                if (w.size >= 5) amount = w[4]
            }
            if (id == null || id.contains("{")) return
            try {
                run.given.merge(id, maxOf(1, amount.toInt()), Integer::sum)
            } catch (e: NumberFormatException) {
                run.given.merge(id, 1, Integer::sum)
            }
        }

        private fun path(uuid: UUID, id: String): String = "/v1/players/" + uuid + "/quests/" + ApiWriter.seg(id)

        internal fun anchorKey(run: QuestRun): InteractionKey? = run.anchor?.let { InteractionKey(it) }

        internal fun params(event: JsonObject): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            for ((k, v) in Json.`object`(event, "params").entrySet()) {
                out[k] = if (v.isJsonPrimitive) v.asString else ""
            }
            return out
        }

        /** A text with `&` colour codes as a component. */
        @Suppress("DEPRECATION") // translateAlternateColorCodes: the quest texts are legacy-formatted
        internal fun legacy(text: String) =
            LegacyComponentSerializer.legacySection().deserialize(ChatColor.translateAlternateColorCodes('&', text))
    }
}
