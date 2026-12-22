package me.hektortm.wossystems.systems.moderation

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json
import java.time.Instant
import java.util.Locale
import java.util.UUID

/** What a moderation entry is; [id] is its name in the API. */
enum class EntryKind {
    NOTE, WARNING, MUTE, KICK, BAN;

    val id: String = name.lowercase(Locale.ROOT)
}

/** One entry of a player's history as the API sends it. [actor] null: the console. */
data class ModerationEntry(
    val id: Long, val player: UUID, val playerName: String, val kind: EntryKind, val reason: String,
    val actor: UUID?, val actorName: String, val createdAt: Instant, val expiresAt: Instant?,
    val confirmedAt: Instant?, val revokedAt: Instant?, val revokedBy: UUID?, val revokedByName: String?,
    val replacedBy: Long?,
) {

    /** Whether this is a mute or ban in force at `now` (no end: permanent). */
    fun activeAt(now: Instant): Boolean =
        (kind == EntryKind.MUTE || kind == EntryKind.BAN) && revokedAt == null && (expiresAt == null || expiresAt.isAfter(now))

    companion object {
        /** Null for a kind this version does not know. */
        fun fromJson(json: JsonObject): ModerationEntry? {
            val kind = EntryKind.entries.find { it.id == Json.str(json, "kind") } ?: return null
            return ModerationEntry(
                Json.lng(json, "id", 0), UUID.fromString(Json.str(json, "player_uuid")), Json.str(json, "player_name", "?"),
                kind, Json.str(json, "reason", ""), uuid(json, "actor_uuid"), Json.str(json, "actor_name", "?"),
                instant(json, "created_at") ?: Instant.EPOCH, instant(json, "expires_at"),
                instant(json, "confirmed_at"), instant(json, "revoked_at"), uuid(json, "revoked_by_uuid"), Json.str(json, "revoked_by_name"),
                Json.lng(json, "replaced_by", 0).takeIf { it != 0L },
            )
        }

        private fun uuid(json: JsonObject, field: String): UUID? = Json.str(json, field)?.let(UUID::fromString)

        private fun instant(json: JsonObject, field: String): Instant? = Json.str(json, field)?.let(Instant::parse)
    }
}
