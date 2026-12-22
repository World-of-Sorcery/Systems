package me.hektortm.wossystems.systems.moderation.filter

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.Json
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Executor

/** The routes of wos-api for the chat filter, reports and shared addresses, off the server thread (`async`). Every write has a key of its own: sent twice, saved once. */
class FilterClient(private val api: WosApi, private val async: Executor, private val server: String) {

    fun words(): CompletableFuture<List<FilterWord>> = run {
        val answer = api.getJson("$ROOT/filter")
        if (answer == null || !answer.isJsonObject) throw ApiException(502, "bad_answer", "the API sent no word list")
        Json.array(answer.asJsonObject, "words").map { FilterWord.fromJson(it.asJsonObject) }
    }

    fun putCase(c: ChatCase): CompletableFuture<Unit> {
        val body = mapOf(
            "kind" to c.kind.id, "player" to c.player.toString(), "words" to c.words.toList(), "server" to server, "lines" to c.lines.map(::line),
        ) + (c.reporter?.let { mapOf("reporter" to it.uuid.toString(), "reporter_name" to it.name, "reason" to it.reason) } ?: mapOf())
        return put("cases/${c.key}", body)
    }

    fun putMessage(id: UUID, m: PrivateMessage): CompletableFuture<Unit> = put(
        "dms/$id",
        mapOf(
            "from" to m.from.toString(), "from_name" to m.fromName, "to" to m.to.toString(), "to_name" to m.toName,
            "text" to m.text, "sent_at" to m.sentAt.toString(),
        ),
    )

    /** Tells from which address a player joined; answers with the players on it who are banned now, for staff to know. */
    fun joined(player: UUID, ip: String): CompletableFuture<List<String>> = run {
        val answer = api.send("PUT", "$ROOT/players/$player/ip", mapOf("ip" to ip), mapOf())
        if (answer == null || !answer.isJsonObject) throw ApiException(502, "bad_answer", "the API sent no list")
        Json.array(answer.asJsonObject, "banned").map { it.asString }
    }

    private fun line(l: ChatLine): Map<String, Any> = mapOf(
        "id" to l.id.toString(), "at" to l.at.toString(), "uuid" to l.player.toString(), "name" to l.name, "text" to l.text,
        "hits" to l.hits.map { listOf(it.start, it.end) },
    )

    private fun put(path: String, body: Map<String, Any>): CompletableFuture<Unit> = run { api.send("PUT", "$ROOT/$path", body, mapOf()) }

    private fun <T> run(work: () -> T): CompletableFuture<T> =
        CompletableFuture.supplyAsync({
            try {
                work()
            } catch (e: ApiException) {
                throw CompletionException(e)
            }
        }, async)

    private companion object {
        const val ROOT = "/v1/server/moderation"
    }
}
