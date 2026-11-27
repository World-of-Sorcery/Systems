package me.hektortm.wossystems.systems.quests

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json

/**
 * One player's progress in one quest or sequence, on one published version.
 * Saved as the `run` document of `game.player_quest`; everything
 * here survives a logout.
 */
class QuestRun(
    @get:JvmName("questId") val questId: String,
    @get:JvmName("version") val version: Int,
    @get:JvmName("type") val type: String,
) {

    @get:JvmName("status") @set:JvmName("status")
    var status: String = ACTIVE

    /** Nodes that wait (wait_for, click, wait, join). */
    @get:JvmName("active") val active: MutableSet<String> = LinkedHashSet()

    /** Per node: events / clicks so far, a join's arrivals. */
    private val counts = LinkedHashMap<String, Int>()

    /** Per node: milliseconds spent waiting there while online (time limits, Wait). */
    private val elapsed = LinkedHashMap<String, Long>()

    /** Per click node: wrong clicks so far. */
    private val wrong = LinkedHashMap<String, Int>()

    @get:JvmName("score")
    var score: Int = 0
        private set

    /** The interaction key the sequence started on ("block:world:x:y:z", "npc:7"). */
    @get:JvmName("anchor") @set:JvmName("anchor")
    var anchor: String? = null

    /** Custom item id → amount the sequence gave / took (undone on cancel / fail). */
    @get:JvmName("given") val given: MutableMap<String, Int> = LinkedHashMap()
    @get:JvmName("taken") val taken: MutableMap<String, Int> = LinkedHashMap()

    /** Click nodes whose state display stands from their step on. */
    @get:JvmName("displays") val displays: MutableSet<String> = LinkedHashSet()

    /** A sequence started from a quest: the quest and its Run sequence node. */
    @get:JvmName("parentQuest")
    var parentQuest: String? = null
        private set

    @get:JvmName("parentNode")
    var parentNode: String? = null
        private set

    /** A finished click node with "one click too many fails": its id, while the next step runs. */
    @get:JvmName("overshoot") @set:JvmName("overshoot")
    var overshoot: String? = null

    /** The last Checkpoint passed, and per checkpoint node how often the run went back to it. */
    @get:JvmName("checkpoint")
    var checkpoint: QuestCheckpoint? = null
        private set

    private val rewinds = LinkedHashMap<String, Int>()

    @get:JvmName("sequence") val sequence: Boolean get() = "sequence" == type

    @get:JvmName("running") val running: Boolean get() = ACTIVE == status

    fun addScore(n: Int) {
        score += n
    }

    fun parent(quest: String, node: String) {
        parentQuest = quest
        parentNode = node
    }

    fun count(node: String): Int = counts[node] ?: 0
    fun addCount(node: String, n: Int): Int = counts.merge(node, n, Integer::sum)!!
    fun elapsed(node: String): Long = elapsed[node] ?: 0L
    fun addElapsed(node: String, ms: Long): Long = elapsed.merge(node, ms, java.lang.Long::sum)!!
    fun wrongClicks(node: String): Int = wrong[node] ?: 0
    fun addWrong(node: String): Int = wrong.merge(node, 1, Integer::sum)!!

    fun rewindsTo(node: String): Int = rewinds[node] ?: 0

    /** A Checkpoint node was passed: a later failure comes back to the run as it is now. */
    fun passCheckpoint(node: String) {
        checkpoint = QuestCheckpoint(node, score, anchor, given, taken, displays)
    }

    /**
     * A failure: back to the last checkpoint, if one was passed and it has
     * tries left (`maxTries` 0 = no limit). Score, anchor, given and taken
     * items and displays become what they were there; every waiting node is
     * dropped. Returns what the engine must undo in game, or null (the failure
     * goes through).
     */
    fun rewind(maxTries: Int): QuestCheckpoint.Rewind? {
        val c = checkpoint
        if (c == null || (maxTries > 0 && rewindsTo(c.node) >= maxTries)) return null
        val r = QuestCheckpoint.Rewind(c.node,
            QuestCheckpoint.since(c.given, given), QuestCheckpoint.since(c.taken, taken), score - c.score)
        score = c.score
        anchor = c.anchor
        given.clear()
        given.putAll(c.given)
        taken.clear()
        taken.putAll(c.taken)
        displays.clear()
        displays.addAll(c.displays)
        active.clear()
        counts.clear()
        elapsed.clear()
        wrong.clear()
        overshoot = null
        rewinds.merge(c.node, 1, Integer::sum)
        return r
    }

    /** Forgets what a node counted (entered again, or left). */
    fun reset(node: String) {
        counts.remove(node)
        elapsed.remove(node)
        wrong.remove(node)
    }

    // ── JSON ──

    fun toJson(): JsonObject {
        val o = JsonObject()
        o.addProperty("quest_id", questId)
        o.addProperty("version", version)
        o.addProperty("type", type)
        o.addProperty("status", status)
        o.add("active", strings(active))
        o.add("counts", ints(counts))
        o.add("elapsed", longs(elapsed))
        o.add("wrong", ints(wrong))
        o.addProperty("score", score)
        anchor?.let { o.addProperty("anchor", it) }
        o.add("given", ints(given))
        o.add("taken", ints(taken))
        o.add("displays", strings(displays))
        parentQuest?.let { o.addProperty("parent_quest", it) }
        parentNode?.let { o.addProperty("parent_node", it) }
        overshoot?.let { o.addProperty("overshoot", it) }
        checkpoint?.let { o.add("checkpoint", it.toJson()) }
        if (rewinds.isNotEmpty()) o.add("rewinds", ints(rewinds))
        return o
    }

    companion object {
        const val ACTIVE: String = "active"

        /** A saved run; null when the document is not one (an empty or old row). */
        @JvmStatic
        fun fromJson(o: JsonObject): QuestRun? {
            val id = Json.str(o, "quest_id", "")
            if (id.isEmpty()) return null
            val r = QuestRun(id, Json.integer(o, "version", 0), Json.str(o, "type", "quest"))
            r.status = Json.str(o, "status", ACTIVE)
            r.active.addAll(Json.strings(o, "active"))
            readInts(Json.`object`(o, "counts"), r.counts)
            for ((k, v) in Json.`object`(o, "elapsed").entrySet()) r.elapsed[k] = v.asLong
            readInts(Json.`object`(o, "wrong"), r.wrong)
            r.score = Json.integer(o, "score", 0)
            r.anchor = Json.str(o, "anchor")
            readInts(Json.`object`(o, "given"), r.given)
            readInts(Json.`object`(o, "taken"), r.taken)
            r.displays.addAll(Json.strings(o, "displays"))
            r.parentQuest = Json.str(o, "parent_quest")
            r.parentNode = Json.str(o, "parent_node")
            r.overshoot = Json.str(o, "overshoot")
            r.checkpoint = QuestCheckpoint.fromJson(Json.`object`(o, "checkpoint"))
            readInts(Json.`object`(o, "rewinds"), r.rewinds)
            return r
        }

        private fun strings(list: Iterable<String>): JsonArray {
            val a = JsonArray()
            for (s in list) a.add(s)
            return a
        }

        private fun ints(m: Map<String, Int>): JsonObject {
            val o = JsonObject()
            m.forEach { (k, v) -> o.addProperty(k, v) }
            return o
        }

        private fun longs(m: Map<String, Long>): JsonObject {
            val o = JsonObject()
            m.forEach { (k, v) -> o.addProperty(k, v) }
            return o
        }

        private fun readInts(o: JsonObject, into: MutableMap<String, Int>) {
            for ((k, v) in o.entrySet()) into[k] = v.asInt
        }
    }
}
