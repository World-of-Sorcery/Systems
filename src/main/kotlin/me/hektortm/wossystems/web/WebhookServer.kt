package me.hektortm.wossystems.web

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import me.hektortm.wosCore.WoSCore
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import org.bukkit.Bukkit
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class WebhookServer @Throws(IOException::class) constructor(private val plugin: WoSSystems, private val daoHub: DAOHub) {

    private val secret: String? = plugin.config.getString("webhook.secret")
    private val live: Boolean = WebhookRules.refusesContent(WoSCore.identity())
    private val actions = WebActions(plugin, daoHub)
    private val server: HttpServer = HttpServer.create(InetSocketAddress(plugin.config.getInt("webhook.port", 8090)), 0)

    init {
        server.createContext("/api/invalidate") { handleInvalidate(it) }
        server.createContext("/api/action") { handleAction(it) }
        server.executor = Executors.newFixedThreadPool(2)
    }

    fun start() {
        server.start()
        plugin.logger.info("[Webhook] Listening on port " + plugin.config.getInt("webhook.port", 8090))
    }

    fun stop() {
        server.stop(0)
    }

    private fun parseUUID(raw: String): UUID = UUID.fromString(if (raw.contains("-")) raw else WebhookRules.withDashes(raw))

    @Throws(IOException::class)
    private fun handleInvalidate(exchange: HttpExchange) {
        // Only POST
        if (!exchange.requestMethod.equals("POST", ignoreCase = true)) {
            respond(exchange, 405, "Method Not Allowed")
            return
        }

        // Validate secret
        val auth = exchange.requestHeaders.getFirst("x-webhook-secret")
        if (auth == null || auth != secret) {
            respond(exchange, 401, "Unauthorized")
            return
        }

        // Parse body
        val body = String(exchange.requestBody.readAllBytes(), StandardCharsets.UTF_8)

        try {
            val json = JsonParser.parseString(body).asJsonObject
            plugin.logger.info("[Webhook] Parsed OK")

            val type = json.get("type").asString
            plugin.logger.info("[Webhook] Type: $type")

            val id = json.get("id").asString
            plugin.logger.info("[Webhook] ID: $id")

            val editorUUID = WebhookRules.editor(if (json.has("editor_uuid") && !json.get("editor_uuid").isJsonNull) json.get("editor_uuid").asString else null)
            plugin.logger.info("[Webhook] UUID: $editorUUID")

            if (!WebhookRules.accept(type, live)) {
                plugin.logger.info("[Webhook] Ignored $type $id on live (loads at restart)")
                respond(exchange, 200, "{\"ignored\":true}")
                return
            }

            Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable { daoHub.handleWebhookInvalidation(type, id, editorUUID) })

            respond(exchange, 200, "{\"status\":\"ok\"}")
        } catch (e: Exception) {
            plugin.logger.warning("[Webhook] Failed at: " + e.javaClass.simpleName + " - " + e.message)
            respond(exchange, 400, "{\"error\":\"invalid payload\"}")
        }
    }

    /**
     * A portal button for the portal user's own player (wos-api checked the
     * permission): {"action", "id", "amount", "player_uuid"}. Runs on the main
     * thread and answers with the outcome, e.g. 409 when the player is offline.
     */
    @Throws(IOException::class)
    private fun handleAction(exchange: HttpExchange) {
        if (!exchange.requestMethod.equals("POST", ignoreCase = true)) {
            respond(exchange, 405, "{\"code\":\"method_not_allowed\",\"message\":\"POST only\"}")
            return
        }
        val auth = exchange.requestHeaders.getFirst("x-webhook-secret")
        if (secret.isNullOrBlank() || secret != auth) {
            respond(exchange, 401, "{\"code\":\"unauthorized\",\"message\":\"bad webhook secret\"}")
            return
        }

        val action: String
        val id: String
        val amount: Int
        val player: UUID
        try {
            val json = JsonParser.parseString(String(exchange.requestBody.readAllBytes(), StandardCharsets.UTF_8)).asJsonObject
            action = json.get("action").asString
            id = json.get("id").asString
            amount = if (json.has("amount")) maxOf(1, minOf(64, json.get("amount").asInt)) else 1
            player = parseUUID(json.get("player_uuid").asString)
        } catch (e: Exception) {
            respond(exchange, 400, "{\"code\":\"invalid_payload\",\"message\":\"invalid payload\"}")
            return
        }

        val result: WebActions.Result = try {
            Bukkit.getScheduler().callSyncMethod(plugin, Callable { actions.run(action, id, amount, player) }).get(5, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            WebActions.Result(504, "timeout", "The server did not answer in time")
        } catch (e: Exception) {
            plugin.logger.warning("[Webhook] action $action $id failed: $e")
            WebActions.Result(500, "failed", "The action failed on the server")
        }
        plugin.logger.info("[Webhook] action " + action + " " + id + " for " + player + ": " + result.code)

        val out = JsonObject()
        out.addProperty("code", result.code)
        out.addProperty("message", result.message)
        respond(exchange, result.status, out.toString())
    }

    @Throws(IOException::class)
    private fun respond(exchange: HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.set("Content-Type", "application/json")
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }
}
