package me.hektortm.wossystems.systems.quests

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.quests.model.QuestDef
import java.util.UUID

/**
 * Where runs and completions are kept between logins: the player's session rows
 * (`quests`, `completedQuests`) and the API (`/v1/players/{uuid}/quests/{id}`).
 */
internal class QuestSaves(private val sessions: PlayerSessions, private val writer: ApiWriter) {

    /** The runs a player's session holds that are still going. */
    fun running(uuid: UUID): List<QuestRun> {
        val s = sessions.get(uuid) ?: return listOf()
        return s.quests.values.mapNotNull { row -> QuestRun.fromJson(Json.`object`(row, "run"))?.takeIf { it.running } }
    }

    /** Saves a run as it is now: into the session row and to the API. */
    fun save(uuid: UUID, run: QuestRun) {
        val row = JsonObject()
        row.addProperty("quest_id", run.questId)
        row.addProperty("status", run.status)
        row.addProperty("version", run.version)
        row.add("run", run.toJson())
        sessions.get(uuid)?.quests?.put(run.questId, row)
        writer.put(path(uuid, run.questId), row)
    }

    /** A quest (not a sequence) ended: the API keeps every end, the session the successful ones. */
    fun completion(uuid: UUID, def: QuestDef, success: Boolean, outcome: String?) {
        if (success) sessions.get(uuid)?.completedQuests?.add(def.id)
        val b = LinkedHashMap(ApiWriter.body("success", success, "version", def.version))
        if (outcome != null) b["outcome"] = outcome
        writer.post(path(uuid, def.id) + "/completions", b)
    }

    fun completed(uuid: UUID, id: String): Boolean = sessions.get(uuid)?.completedQuests?.contains(id) == true

    /** Staff reset: the quest counts as not done here (the API's history stays). */
    fun forgetCompletion(uuid: UUID, id: String) {
        sessions.get(uuid)?.completedQuests?.remove(id)
    }

    /** Whether another server already saved this player's runs while taking them over. */
    fun savedByHandoff(uuid: UUID): Boolean = sessions.wasLeavingSaved(uuid)

    private companion object {
        fun path(uuid: UUID, id: String): String = "/v1/players/" + uuid + "/quests/" + ApiWriter.seg(id)
    }
}
