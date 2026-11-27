package me.hektortm.wossystems.systems.quests

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json

/**
 * What a run looked like when it passed a Checkpoint node: a later failure
 * puts it back to this (see [QuestRun.rewind]). Saved inside the run
 * document as `checkpoint`.
 */
class QuestCheckpoint internal constructor(
    @get:JvmName("node") val node: String,
    internal val score: Int,
    internal val anchor: String?,
    given: Map<String, Int>,
    taken: Map<String, Int>,
    displays: Set<String>,
) {
    internal val given: Map<String, Int> = LinkedHashMap(given)
    internal val taken: Map<String, Int> = LinkedHashMap(taken)
    internal val displays: Set<String> = LinkedHashSet(displays)

    /**
     * What a rewind hands back: custom items to take from the player (given
     * since the checkpoint), ingredients to give back (taken since), and the
     * score difference to undo.
     */
    @JvmRecord
    data class Rewind(val node: String, val takeBack: Map<String, Int>, val giveBack: Map<String, Int>, val scoreUndone: Int)

    internal fun toJson(): JsonObject {
        val o = JsonObject()
        o.addProperty("node", node)
        o.addProperty("score", score)
        if (anchor != null) o.addProperty("anchor", anchor)
        o.add("given", ints(given))
        o.add("taken", ints(taken))
        val d = JsonArray()
        displays.forEach { d.add(it) }
        o.add("displays", d)
        return o
    }

    internal companion object {
        /** now − then per item, only what grew. */
        fun since(then: Map<String, Int>, now: Map<String, Int>): Map<String, Int> {
            val out = LinkedHashMap<String, Int>()
            now.forEach { (id, n) ->
                val more = n - (then[id] ?: 0)
                if (more > 0) out[id] = more
            }
            return out
        }

        fun fromJson(o: JsonObject): QuestCheckpoint? {
            val node = Json.str(o, "node", "")
            if (node.isEmpty()) return null
            val given = LinkedHashMap<String, Int>()
            val taken = LinkedHashMap<String, Int>()
            readInts(Json.`object`(o, "given"), given)
            readInts(Json.`object`(o, "taken"), taken)
            return QuestCheckpoint(node, Json.integer(o, "score", 0), Json.str(o, "anchor"), given, taken,
                LinkedHashSet(Json.strings(o, "displays")))
        }

        private fun ints(m: Map<String, Int>): JsonObject {
            val o = JsonObject()
            m.forEach { (k, v) -> o.addProperty(k, v) }
            return o
        }

        private fun readInts(o: JsonObject, into: MutableMap<String, Int>) {
            for ((k, v) in o.entrySet()) into[k] = v.asInt
        }
    }
}
