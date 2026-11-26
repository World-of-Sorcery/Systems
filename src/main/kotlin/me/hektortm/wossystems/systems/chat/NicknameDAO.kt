package me.hektortm.wossystems.systems.chat

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSessions
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.logging.Logger

/**
 * Nicknames: each player's active nickname (in their [PlayerSession]; the
 * API also keeps the history), pending change requests awaiting staff review,
 * and nicknames reserved for a specific player.
 *
 * Request/reservation lookups are rare staff commands, so they read the API
 * directly (blocking) instead of being cached.
 */
class NicknameDAO(s: ApiServices) {
    private val api: WosApi = s.api
    private val sessions: PlayerSessions = s.sessions
    private val writer: ApiWriter = s.writer
    private val log: Logger = s.log

    /** Sets the player's nickname (and appends it to their history). */
    @Suppress("UNUSED_PARAMETER") // username: the API takes the player's own
    fun saveNickname(uuid: UUID, username: String?, nickname: String) {
        sessions.get(uuid)?.setNickname(nickname)
        writer.put("/v1/players/$uuid/nickname", body("nickname", nickname))
    }

    /** Clears the active nickname; the history is kept. */
    fun resetNickname(uuid: UUID) {
        sessions.get(uuid)?.setNickname(null)
        writer.delete("/v1/players/$uuid/nickname")
    }

    /** The active nickname, or `null`. */
    fun getNickname(uuid: UUID): String? = sessions.getOrFetch(uuid)?.nickname()

    /**
     * Resolves a username or nickname to the player's display name (nickname if
     * set, else username); `null` if no player matches.
     */
    fun getRealNameOrNickname(input: String): String? =
        try {
            val row = api.getJson("/v1/server/nicknames/lookup?name=" + URLEncoder.encode(input, StandardCharsets.UTF_8)).asJsonObject
            Json.str(row, "nickname") ?: Json.str(row, "username")
        } catch (e: ApiException) {
            if (!e.isNotFound) log.warning("[Nicknames] lookup of '" + input + "' failed: " + e.message)
            null
        }

    // ─── Change requests ────────────────────────────────────────────────────────

    /** Submits (or replaces) a change request; `"reset"` requests clearing the nickname. */
    fun requestNicknameChange(uuid: UUID, nickname: String) {
        writer.put("/v1/server/nick-requests/$uuid", body("nickname", nickname))
    }

    /** Applies the pending request (or reset) and removes it. */
    fun approveNicknameChange(uuid: UUID) {
        val requested = getNickRequests()[uuid] ?: return
        if ("reset".equals(requested, ignoreCase = true)) resetNickname(uuid) else saveNickname(uuid, null, requested)
        writer.delete("/v1/server/nick-requests/$uuid")
    }

    fun denyNicknameChange(uuid: UUID) {
        writer.delete("/v1/server/nick-requests/$uuid")
    }

    /** Pending requests, `uuid → requested nickname`. */
    fun getNickRequests(): Map<UUID, String> = uuidMap("/v1/server/nick-requests")

    // ─── Reservations ───────────────────────────────────────────────────────────

    fun reserveNickname(uuid: UUID, nickname: String) {
        writer.put("/v1/server/reserved-nicks/$uuid", body("nickname", nickname))
    }

    fun unreserveNickname(uuid: UUID) {
        writer.delete("/v1/server/reserved-nicks/$uuid")
    }

    fun isNicknameReserved(nickname: String): Boolean = getReservedNicknames().values.any { it.equals(nickname, ignoreCase = true) }

    /** Reservations, `uuid → nickname`. */
    fun getReservedNicknames(): Map<UUID, String> = uuidMap("/v1/server/reserved-nicks")

    private fun uuidMap(path: String): Map<UUID, String> {
        val out = HashMap<UUID, String>()
        try {
            for (el in api.getJson(path).asJsonArray) {
                val row = el.asJsonObject
                out[UUID.fromString(Json.str(row, "uuid"))] = Json.str(row, "nickname")!!
            }
        } catch (e: ApiException) {
            log.warning("[Nicknames] " + path + " failed: " + e.message)
        }
        return out
    }
}
