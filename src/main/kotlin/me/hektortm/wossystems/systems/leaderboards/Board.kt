package me.hektortm.wossystems.systems.leaderboards

import com.google.gson.JsonElement
import me.hektortm.wossystems.content.Json
import java.util.UUID

/** A leaderboard as the API answers it: locked (frozen) or live, and its entries, best first. */
@JvmRecord
data class Board(val locked: Boolean, val entries: List<Entry>) {

    @JvmRecord
    data class Entry(val rank: Int, val uuid: UUID, val name: String?, val value: Long)

    /** The entry at this rank (1 is the best), or null when nobody holds it. */
    fun entry(rank: Int): Entry? = entries.firstOrNull { it.rank == rank }

    companion object {
        @JvmField
        val EMPTY = Board(false, listOf())

        /** The API's `{"ranks": [{uuid, rank, value}]}` as player → own rank; unreadable rows are left out. */
        @JvmStatic
        fun parseRanks(answer: JsonElement?): MutableMap<UUID, Int> {
            val out = HashMap<UUID, Int>()
            if (answer == null || !answer.isJsonObject) return out
            for (el in Json.array(answer.asJsonObject, "ranks")) {
                if (!el.isJsonObject) continue
                val r = el.asJsonObject
                try {
                    out[UUID.fromString(Json.str(r, "uuid"))] = Json.integer(r, "rank", 0)
                } catch (ignored: IllegalArgumentException) {
                    // a broken row is skipped
                } catch (ignored: NullPointerException) {
                    // a broken row is skipped
                }
            }
            return out
        }

        /** The API's answer as a board; anything unreadable is [EMPTY] (an unreadable entry is left out). */
        @JvmStatic
        fun parse(answer: JsonElement?): Board {
            if (answer == null || !answer.isJsonObject) return EMPTY
            val o = answer.asJsonObject
            val entries = ArrayList<Entry>()
            for (el in Json.array(o, "entries")) {
                if (!el.isJsonObject) continue
                val e = el.asJsonObject
                try {
                    entries.add(Entry(Json.integer(e, "rank", 0), UUID.fromString(Json.str(e, "uuid")), Json.str(e, "name"), Json.lng(e, "value", 0)))
                } catch (ignored: IllegalArgumentException) {
                    // a broken entry is skipped, the rest still shows
                } catch (ignored: NullPointerException) {
                    // a broken entry is skipped, the rest still shows
                }
            }
            return Board(Json.bool(o, "locked", false), java.util.List.copyOf(entries))
        }
    }
}
