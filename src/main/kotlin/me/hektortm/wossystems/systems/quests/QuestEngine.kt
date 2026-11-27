package me.hektortm.wossystems.systems.quests

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.quests.model.QuestDef
import me.hektortm.wossystems.systems.quests.model.QuestNode
import me.hektortm.wossystems.util.Operations
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import kotlin.math.abs

/**
 * Runs quests and sequences (spec 2026-10-15-quest-builder-sequences-design §4).
 * A run walks its published version's graph ([QuestSteps]): nodes that don't wait
 * run at once, nodes that wait (Wait for, Click, Wait, Join, Run sequence) stay
 * active until an event, a click or the clock moves them on. Runs are kept per
 * player ([QuestRuns]), saved through the API ([QuestSaves]) and resumed after a logout.
 */
class QuestEngine(internal val plugin: WoSSystems, internal val hub: DAOHub) {

    /** Why a start was refused (or that it worked). */
    enum class Start { STARTED, UNKNOWN, ACTIVE, DONE, COOLDOWN, CONDITIONS, BUSY }

    internal val store: QuestStore = hub.questStore
    internal val saves = QuestSaves(hub.sessions, store.writer)
    private val runs = QuestRuns()
    internal val steps = QuestSteps(this)
    internal val places = QuestPlaces(hub)
    internal val visuals = QuestVisuals(plugin, hub)
    @get:JvmName("clicks") val clicks = QuestClicks(this)
    private val tracker = QuestTracker(this)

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

    fun runsOf(p: Player): MutableMap<String, QuestRun> = runs.of(p)

    /** Whether the player has a quest or sequence going (the cheapest check before reading an event). */
    fun hasRuns(p: Player): Boolean = runs.ifAny(p.uniqueId) != null

    fun runningSequence(p: Player): QuestRun? = runs.runningSequence(p)

    internal fun defOf(r: QuestRun): QuestDef? = store.version(r.questId, r.version)

    fun title(id: String): String = store.title(id)

    fun published(): Collection<QuestDef> = store.all()

    /** The player's saved runs, after login: older versions are fetched off the main thread. */
    fun load(p: Player) {
        val saved = saves.running(p.uniqueId)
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
        val savedElsewhere = saves.savedByHandoff(p.uniqueId)
        if (mine != null && !savedElsewhere) mine.values.forEach { saves.save(p.uniqueId, it) }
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
        runs.remove(p.uniqueId)?.let { rewinding.removeAll(it.values) }
        visuals.clearAll(p)
        tracker.clear(p)
        load(p)
    }

    /**
     * Hand-off to another server while the player is still connected here: saves the runs as
     * [unload] would, but keeps them and the visuals (the switch may still fail).
     */
    fun saveForLeaving(uuid: UUID) {
        runs.ifAny(uuid)?.values?.forEach { saves.save(uuid, it) }
    }

    // ── starting ──

    fun start(p: Player, id: String, anchor: String?): Start {
        val def = store.latest(id)
        val start = def?.start() ?: return Start.UNKNOWN
        val existing = runsOf(p)[id]
        if (existing != null && existing.running) return Start.ACTIVE
        if (def.sequence && runningSequence(p) != null) return Start.BUSY
        if (!def.sequence && !def.repeatable() && saves.completed(p.uniqueId, id)) return Start.DONE
        if (def.cooldown().isNotEmpty() && plugin.conditionHandler.isCooldownActive(p, def.cooldown())) return Start.COOLDOWN
        if (!startConditionsPass(p, def)) return Start.CONDITIONS
        val run = QuestRun(id, def.version, def.type)
        run.anchor = anchor
        runsOf(p)[id] = run
        if (!def.sequence) Utils.info(p, "quests", "started", "%quest%", title(id))
        debug(p, "start " + id + " v" + def.version)
        steps.enter(p, run, def, start.id)
        return Start.STARTED
    }

    fun startConditionsPass(p: Player, def: QuestDef): Boolean {
        val conds = def.startConditions()
        if (conds.isEmpty()) return true
        val handler = plugin.conditionHandler
        if (def.startMatchOne()) return conds.any { handler.evaluate(p, it, null) }
        return handler.checkConditions(p, conds, null)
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
            steps.runCommands(p, run, def, end.strings("commands"), end.id, false)
            steps.runCommands(p, run, def, QuestRules.outcomeCommands(end, outcome), end.id + ":" + outcome, false)
        }
        if (def.cooldown().isNotEmpty()) {
            plugin.actionHandler.executeActions(p, listOf("cooldown give @p " + def.cooldown()), ActionHandler.SourceType.QUEST, def.id, null)
        }
        saves.save(p.uniqueId, run)
        if (!run.sequence) saves.completion(p.uniqueId, def, success, outcome)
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
        else p.sendMessage(legacyComponent(message))
        debug(p, "back to checkpoint " + at.node + " (" + run.rewindsTo(at.node) + "×)")
        rewinding.add(run)
        try {
            steps.enter(p, run, def, next)
        } finally {
            rewinding.remove(run)
        }
        return true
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
        else steps.enter(p, parent, pdef, next)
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
        saves.save(p.uniqueId, run)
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
        saves.forgetCompletion(p.uniqueId, id)
    }

    // ── events ──

    /** Something happened that Wait for nodes may wait on. */
    fun report(p: Player, source: String, entry: String, facts: Map<String, String?>) {
        val mine = runs.ifAny(p.uniqueId) ?: return
        for (run in ArrayList(mine.values)) {
            val def = defOf(run)
            if (def == null || !run.running) continue
            for (node in ArrayList(run.active)) {
                val n = def.node(node)
                if (n == null || !n.isKind("wait_for") || !run.running) continue
                val ev = n.`object`("event")
                val params = QuestEvents.params(ev)
                val s = Json.str(ev, "source", "")
                val e = Json.str(ev, "entry", "")
                val step = QuestEvents.progress(s, e, params, source, entry, facts)
                if (step <= 0) continue
                val target = QuestEvents.target(s, e, params, n.integer("count", 1))
                val now = run.addCount(node, minOf(Int.MAX_VALUE.toLong(), step).toInt())
                debug(p, "event " + source + "." + entry + " → " + node + " " + minOf(now.toLong(), target) + "/" + target)
                if (now >= target) {
                    steps.leave(p, run, node, "next")
                } else {
                    saves.save(p.uniqueId, run)
                    refresh(p)
                }
            }
        }
    }

    // ── the clock ──

    private fun tick() {
        for (p in runs.players()) {
            for (run in ArrayList(runsOf(p).values)) tickRun(p, run)
        }
    }

    private fun tickRun(p: Player, run: QuestRun) {
        val def = defOf(run)
        if (def == null || !run.running) return
        for (node in ArrayList(run.active)) {
            val n = def.node(node)
            if (n == null || !run.running) continue
            if (n.isKind("wait")) {
                val ticks = QuestRules.durationTicks(n.str("duration"))
                if (run.addElapsed(node, TICK_MS) >= maxOf(1L, ticks) * 50) steps.leave(p, run, node, "next")
            } else if (n.isKind("click") && QuestRules.canFail(n)) {
                if (QuestRules.timedOut(n, run.addElapsed(node, TICK_MS))) clicks.fail(p, run, n, "error.time")
            }
        }
    }

    // ── visuals, debug ──

    /** Once a second, for the players with a run (a player without one has nothing drawn). */
    private fun refreshAll() {
        for (p in runs.players()) refresh(p)
    }

    /** Draws the player's holograms, pointers, displays, waypoints and tracker from their runs. */
    internal fun refresh(p: Player) {
        QuestScene.draw(this, p, runsOf(p).values)
        tracker.update(p, runsOf(p).values)
    }

    internal fun debug(p: Player, line: String) {
        if (plugin.debugMode.isOn(p)) plugin.debugMode.tell(p, "§7[Quest] §f$line")
    }

    private companion object {
        const val TICK_MS: Long = 250
    }
}
