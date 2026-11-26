package me.hektortm.wossystems.systems.mail

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.mail.model.Mail
import me.hektortm.wossystems.systems.mail.model.MailAttachment
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Executor
import java.util.logging.Logger

/**
 * The mailbox routes of wos-api. Every call runs off the server thread (`async`) and completes there; callers
 * hop back to the server thread themselves. Mail the plugin creates (overflow, player mail) carries one random key
 * per request, reused by every retry, so a retry never makes a second mail.
 */
class MailClient(private val api: Api, private val async: Executor, private val log: Logger) {

    /** One API call (the real one is [WosApi]); answers the JSON body or null. */
    fun interface Api {
        @Throws(ApiException::class)
        fun call(method: String, path: String, body: Any?, headers: Map<String, String>): JsonElement?
    }

    /** One page of a mailbox with its counts. */
    @JvmRecord
    data class MailPage(val unclaimed: Int, val unread: Int, val total: Int, val items: List<Mail>)

    /** A claim's answer: the mail (claimed now) or the API's error code (mail_claimed, nothing_to_claim …). */
    @JvmRecord
    data class ClaimResult(val mail: Mail?, val error: String?)

    private fun <T> run(work: () -> T): CompletableFuture<T> =
        CompletableFuture.supplyAsync({
            try {
                work()
            } catch (e: ApiException) {
                throw CompletionException(e)
            }
        }, async)

    fun list(player: UUID, before: Long?, limit: Int): CompletableFuture<MailPage> {
        val path = box(player) + "?limit=" + limit + (if (before == null) "" else "&before=$before")
        return run { page(api.call("GET", path, null, mapOf())) }
    }

    fun read(player: UUID, id: Long): CompletableFuture<Void?> =
        run {
            api.call("POST", box(player) + "/" + id + "/read", null, mapOf())
            null
        }

    fun delete(player: UUID, id: Long): CompletableFuture<Void?> =
        run {
            api.call("DELETE", box(player) + "/" + id, null, mapOf())
            null
        }

    /** Claims a mail once: the items may be given only when this answered a mail. */
    fun claim(player: UUID, id: Long): CompletableFuture<ClaimResult> =
        CompletableFuture.supplyAsync({
            try {
                val e = api.call("POST", box(player) + "/" + id + "/claim", null, mapOf())
                if (e != null && e.isJsonObject) ClaimResult(Mail.fromJson(e.asJsonObject), null) else ClaimResult(null, "no_answer")
            } catch (e: ApiException) {
                ClaimResult(null, e.code())
            } catch (e: RuntimeException) {
                // Any failure is an answer, so the caller always frees the player's claim.
                log.warning("[Mail] claim $id failed: $e")
                ClaimResult(null, "failed")
            }
        }, async)

    /** Writes an overflow mail; completes false when the API stayed unavailable (or refused it). */
    fun overflow(player: UUID, reason: String, items: List<MailAttachment>): CompletableFuture<Boolean> {
        val body = mapOf("key" to UUID.randomUUID().toString(), "reason" to reason, "attachments" to json(items))
        return CompletableFuture.supplyAsync({ retried("POST", box(player) + "/overflow", body) == null }, async)
    }

    /** Sends a player's package; completes with null when sent, else the API's error code (mailbox_full …). */
    fun sendPlayerMail(recipient: UUID, sender: UUID, subject: String, body: String, items: List<MailAttachment>): CompletableFuture<String?> {
        val req = mapOf(
            "key" to UUID.randomUUID().toString(), "sender_uuid" to sender.toString(),
            "subject" to subject, "body" to body, "attachments" to json(items),
        )
        return CompletableFuture.supplyAsync({ retried("POST", box(recipient) + "/player", req) }, async)
    }

    /** Sends a preset; completes with the number of mails made. `targets`: uuids, or "online" / "all". */
    fun sendPreset(preset: String, targets: Any, source: String, actor: UUID?): CompletableFuture<Int> {
        val req = mapOf("preset" to preset, "targets" to targets, "source" to source)
        val headers = if (actor == null) mapOf() else mapOf("X-Actor-Uuid" to actor.toString())
        return run {
            val e = api.call("POST", "/v1/server/mail/send", req, headers)
            if (e != null && e.isJsonObject) Json.integer(e.asJsonObject, "count", 0) else 0
        }
    }

    /** A player's uuid by name (anyone who ever joined); fails with the API's 404 for an unknown name. */
    fun uuidOf(name: String): CompletableFuture<UUID> =
        run {
            val e = api.call("GET", "/v1/players/by-name/" + URLEncoder.encode(name, StandardCharsets.UTF_8), null, mapOf())
            val uuid = if (e != null && e.isJsonObject) Json.str(e.asJsonObject, "uuid") else null
            if (uuid == null) throw ApiException(404, "player_not_found", "no player $name")
            UUID.fromString(uuid)
        }

    /** The mailbox's look (the settings JSON the portal saves). */
    fun settings(): CompletableFuture<String> =
        run {
            val e = api.call("GET", "/v1/content/mail", null, mapOf())
            if (e == null || !e.isJsonObject) return@run "{}"
            e.asJsonObject.get("settings")?.toString() ?: "{}"
        }

    /** A keyed write, retried while the API is unavailable: null when it went through, else the error code. */
    private fun retried(method: String, path: String, body: Any): String? {
        var attempt = 1
        while (true) {
            try {
                api.call(method, path, body, mapOf())
                return null
            } catch (e: ApiException) {
                if (!e.isUnavailable || attempt >= ATTEMPTS) {
                    if (e.isUnavailable) log.warning("[Mail] " + method + " " + path + " failed: " + e.message)
                    return e.code() ?: "unavailable"
                }
                try {
                    Thread.sleep(500L * attempt)
                } catch (ie: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return "interrupted"
                }
            }
            attempt++
        }
    }

    companion object {
        private const val ATTEMPTS = 4

        /** The real client: GETs through [WosApi.getJson] (retried reads), writes through [WosApi.send]. */
        @JvmStatic
        fun of(wos: WosApi, async: Executor, log: Logger): MailClient =
            MailClient({ method, path, body, headers -> if ("GET" == method) wos.getJson(path) else wos.send(method, path, body, headers) }, async, log)

        private fun box(player: UUID): String = "/v1/players/$player/mail"

        @JvmStatic
        fun page(e: JsonElement?): MailPage {
            val o = if (e != null && e.isJsonObject) e.asJsonObject else JsonObject()
            val items = Json.array(o, "items").filter { it.isJsonObject }.map { Mail.fromJson(it.asJsonObject) }
            return MailPage(Json.integer(o, "unclaimed", 0), Json.integer(o, "unread", 0), Json.integer(o, "total", 0), java.util.List.copyOf(items))
        }

        private fun json(items: List<MailAttachment>): JsonArray {
            val out = JsonArray()
            for (a in items) out.add(a.toJson())
            return out
        }
    }
}
