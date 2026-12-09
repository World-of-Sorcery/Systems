package me.hektortm.wossystems.systems.mail.model

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.leaderboards.RewardBoard
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.UUID

/**
 * One mail in a player's mailbox, as wos-api answers it. `senderKind`: server, player or overflow.
 * `claimable`: it has items or claim commands (only then can it be claimed); otherwise it is only read.
 * `leaderboard`: on a leaderboard reward, the board as it ended (its items are filled in from it); null otherwise.
 */
data class Mail(
    val id: Long,
    val senderKind: String,
    val senderName: String,
    val senderUuid: UUID?,
    val subject: String,
    val body: String,
    val icon: MailIcon?,
    val iconOpened: MailIcon?,
    val attachments: List<MailAttachment>,
    val claimCommands: List<String>,
    val presetId: String?,
    val claimable: Boolean,
    val createdAt: Instant,
    val readAt: Instant?,
    val claimedAt: Instant?,
    val leaderboard: RewardBoard? = null,
) {
    fun claimed(): Boolean = claimedAt != null

    fun read(): Boolean = readAt != null

    companion object {
        fun fromJson(o: JsonObject): Mail {
            val attachments = Json.array(o, "attachments").filter { it.isJsonObject }.map { MailAttachment.of(it.asJsonObject) }
            return Mail(
                Json.lng(o, "id", 0), Json.str(o, "sender_kind", "server"), Json.str(o, "sender_name", "Server"),
                uuid(Json.str(o, "sender_uuid")), Json.str(o, "subject", ""), Json.str(o, "body", ""),
                MailIcon.of(Json.field(o, "icon")), MailIcon.of(Json.field(o, "icon_opened")), java.util.List.copyOf(attachments),
                java.util.List.copyOf(Json.strings(o, "claim_commands")), Json.str(o, "preset_id"), Json.bool(o, "claimable", false),
                time(Json.str(o, "created_at")), timeOrNull(Json.str(o, "read_at")), timeOrNull(Json.str(o, "claimed_at")),
                RewardBoard.of(Json.field(o, "leaderboard")),
            )
        }

        private fun uuid(s: String?): UUID? {
            if (s.isNullOrBlank()) return null
            return try {
                UUID.fromString(s)
            } catch (e: IllegalArgumentException) {
                null
            }
        }

        private fun time(s: String?): Instant = timeOrNull(s) ?: Instant.EPOCH

        /** The API writes RFC 3339 times with an offset ("2026-11-06T12:00:00.5+01:00" or "…Z"). */
        private fun timeOrNull(s: String?): Instant? {
            if (s.isNullOrBlank()) return null
            return try {
                OffsetDateTime.parse(s).toInstant()
            } catch (e: DateTimeParseException) {
                null
            }
        }
    }
}
