package me.hektortm.wossystems.systems.quests

import com.google.gson.JsonElement
import com.google.gson.JsonNull
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.quests.model.QuestDef
import me.hektortm.wossystems.systems.quests.model.QuestNode
import java.util.Locale
import java.util.regex.Pattern

/**
 * The quest engine's decisions that need no server: durations, outcomes by
 * score, where a finished sequence continues in its quest, join arrivals,
 * failure rules, the generated hologram text. Unit-tested.
 */
object QuestRules {

    /** Most steps entered in one go before the engine stops (a loop of nodes that never wait). */
    const val STEP_GUARD: Int = 100

    private val DURATION: Pattern = Pattern.compile("^0*([1-9][0-9]*)(ms|s|t)?\$")

    /** A Wait's duration in ticks (`2s`, `40t`, `500ms`, a bare number is ms); -1 when unreadable. */
    @JvmStatic
    fun durationTicks(text: String?): Long {
        val m = DURATION.matcher(text?.trim()?.lowercase(Locale.ROOT) ?: "")
        if (!m.matches()) return -1
        val n = m.group(1).toLong()
        val ticks = when (m.group(2) ?: "ms") {
            "t" -> n
            "s" -> n * 20
            else -> n / 50
        }
        return maxOf(1L, ticks)
    }

    /** The outcome of an End node for a score: the first whose range holds it; null when none does. */
    @JvmStatic
    fun outcome(end: QuestNode, score: Int): String? {
        for (e in Json.array(end.data, "outcomes")) {
            if (!e.isJsonObject) continue
            val o = e.asJsonObject
            val above = Json.field(o, "min") == null || score >= Json.integer(o, "min", 0)
            val below = Json.field(o, "max") == null || score <= Json.integer(o, "max", 0)
            if (above && below) return Json.str(o, "name", "")
        }
        return null
    }

    /** The commands of an outcome by name (empty when there is none). */
    @JvmStatic
    fun outcomeCommands(end: QuestNode, name: String?): List<String> {
        if (name == null) return listOf()
        for (e in Json.array(end.data, "outcomes")) {
            if (e.isJsonObject && name == Json.str(e.asJsonObject, "name", "")) {
                return Json.strings(e.asJsonObject, "commands")
            }
        }
        return listOf()
    }

    /**
     * Where a quest continues after its Run sequence node's sequence ended: the
     * outcome's own exit if connected, else success / fail; null when that exit
     * is not connected (the quest then ends as fail).
     */
    @JvmStatic
    fun afterSequence(quest: QuestDef, node: String, success: Boolean, outcome: String?): String? {
        if (!outcome.isNullOrEmpty()) {
            quest.next(node, "outcome:$outcome")?.let { return it }
        }
        return quest.next(node, if (success) "success" else "fail")
    }

    /** A join goes on with mode any at the first arrival, with mode all when every incoming edge arrived. */
    @JvmStatic
    fun joinReady(mode: String, arrived: Int, inbound: Int): Boolean {
        if ("any" == mode) return arrived == 1
        return arrived >= maxOf(1, inbound)
    }

    /** A click node's time limit ran out (seconds; 0 = none). */
    @JvmStatic
    fun timedOut(click: QuestNode, elapsedMs: Long): Boolean {
        val f = failRules(click)
        val limit = if (f.isJsonObject) Json.integer(f.asJsonObject, "time_limit", 0) else 0
        return limit > 0 && elapsedMs >= limit * 1000L
    }

    /** The click node can fail (it has failure rules). */
    @JvmStatic
    fun canFail(click: QuestNode): Boolean = failRules(click).isJsonObject

    /** More wrong clicks than allowed (0 = no limit). */
    @JvmStatic
    fun tooManyWrong(click: QuestNode, wrongClicks: Int): Boolean {
        val f = failRules(click)
        val allowed = if (f.isJsonObject) Json.integer(f.asJsonObject, "wrong_clicks", 0) else 0
        return allowed > 0 && wrongClicks > allowed
    }

    @JvmStatic
    fun overshootFails(click: QuestNode): Boolean {
        val f = failRules(click)
        return f.isJsonObject && Json.bool(f.asJsonObject, "overshoot", false)
    }

    private fun failRules(click: QuestNode): JsonElement = Json.field(click.data, "fail") ?: JsonNull.INSTANCE

    /** "oil_shelf" → "oil shelf". */
    @JvmStatic
    fun pretty(id: String?): String = id?.replace('_', ' ')?.replace('-', ' ')?.trim() ?: ""

    /**
     * The text over a click's target: the node's own text, or one made from
     * the step ("Click the stove (1/2)", "Click the stove holding 1× oil").
     */
    @JvmStatic
    fun hologram(click: QuestNode, done: Int): String {
        val own = click.str("hologram")
        if (own.isNotEmpty()) return own
        val text = StringBuilder("Click the ").append(pretty(click.str("target")))
        val holding = click.`object`("holding")
        val item = Json.str(holding, "citem", Json.str(holding, "material", ""))
        if (item.isNotEmpty()) text.append(" holding ").append(Json.integer(holding, "amount", 1)).append("× ").append(pretty(item))
        val clicks = maxOf(1, click.integer("clicks", 1))
        if (clicks > 1) text.append(" (").append(done).append('/').append(clicks).append(')')
        return text.toString()
    }

    /** A Wait for node's objective with {progress} / {count} filled in. */
    @JvmStatic
    fun objective(waitFor: QuestNode, progress: Int, target: Int): String =
        waitFor.str("objective").replace("{progress}", progress.toString()).replace("{count}", target.toString())
}
