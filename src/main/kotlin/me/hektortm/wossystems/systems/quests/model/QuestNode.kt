package me.hektortm.wossystems.systems.quests.model

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json

/**
 * One node of a quest graph: its id, its kind (`start`, `wait_for`,
 * `click`, `check`, `do`, `score`, `wait`,
 * `split`, `join`, `run_sequence`, `end`) and that
 * kind's fields as written by the portal (wos-api `questgraph/model.go`).
 */
@JvmRecord
data class QuestNode(val id: String, val kind: String, val data: JsonObject) {

    fun str(key: String): String = Json.str(data, key, "")

    fun integer(key: String, fallback: Int): Int =
        try {
            Json.integer(data, key, fallback)
        } catch (e: RuntimeException) {
            fallback
        }

    fun flag(key: String, fallback: Boolean): Boolean =
        try {
            Json.bool(data, key, fallback)
        } catch (e: RuntimeException) {
            fallback
        }

    fun `object`(key: String): JsonObject = Json.`object`(data, key)

    fun strings(key: String): List<String> = Json.strings(data, key)

    fun `is`(k: String): Boolean = kind == k
}
