package me.hektortm.wossystems.systems.moderation

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.Json
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Executor

/** A player's whole history, newest first; [strikes]: unrevoked warnings of the last 90 days. */
data class HistoryView(val entries: List<ModerationEntry>, val strikes: Int)

/**
 * The moderation routes of wos-api. Every call runs off the server thread (`async`) and completes there; a failure is
 * an [ApiException] inside the future. `actor` null is the console. Nothing is retried: a second try could punish twice.
 */
class ModerationClient(private val api: WosApi, private val async: Executor) {

    /** `time` is for a mute or ban only; `mayRevoke`: the actor may also end the active one sooner by it. */
    fun create(
        player: UUID, kind: EntryKind, reason: String, time: PunishTime?, actor: UUID?, mayRevoke: Boolean = false,
    ): CompletableFuture<ModerationEntry> {
        val given = mapOf("kind" to kind.id, "reason" to reason) + when (time) {
            null -> mapOf()
            PunishTime.Permanent -> mapOf("permanent" to true)
            is PunishTime.For -> mapOf("duration_seconds" to time.duration.seconds)
        }
        val body = if (mayRevoke) given + ("may_revoke" to true) else given
        return run { entry(api.send("POST", "$ROOT/players/$player/entries", body, actor(actor))) }
    }

    /** Lifts the player's active mute or ban. */
    fun revokeActive(player: UUID, kind: EntryKind, reason: String, actor: UUID?): CompletableFuture<ModerationEntry> =
        run { entry(api.send("POST", "$ROOT/players/$player/revoke", mapOf("kind" to kind.id, "reason" to reason), actor(actor))) }

    fun entry(id: Long): CompletableFuture<ModerationEntry> = run { entry(api.getJson("$ROOT/entries/$id")) }

    fun history(player: UUID): CompletableFuture<HistoryView> = run {
        val o = body(api.getJson("$ROOT/players/$player"))
        HistoryView(Json.array(o, "entries").mapNotNull { ModerationEntry.fromJson(it.asJsonObject) }, Json.integer(o, "strikes", 0))
    }

    /** The player has read a warning. */
    fun confirm(id: Long): CompletableFuture<ModerationEntry> =
        run { entry(api.send("POST", "$ROOT/entries/$id/confirm", null, mapOf())) }

    private fun <T> run(work: () -> T): CompletableFuture<T> =
        CompletableFuture.supplyAsync({
            try {
                work()
            } catch (e: ApiException) {
                throw CompletionException(e)
            }
        }, async)

    private fun entry(e: JsonElement?): ModerationEntry =
        ModerationEntry.fromJson(body(e)) ?: throw ApiException(502, "bad_answer", "the API sent an entry of an unknown kind")

    private fun body(e: JsonElement?): JsonObject =
        if (e != null && e.isJsonObject) e.asJsonObject else throw ApiException(502, "bad_answer", "the API sent no entry")

    private fun actor(uuid: UUID?): Map<String, String> = if (uuid == null) mapOf() else mapOf("X-Actor-Uuid" to uuid.toString())

    private companion object {
        const val ROOT = "/v1/server/moderation"
    }
}
