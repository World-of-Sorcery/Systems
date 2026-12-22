package me.hektortm.wossystems.web

import me.hektortm.wosCore.server.ServerIdentity
import java.util.UUID

/**
 * Decides which webhook messages this server takes. The live server loads content only at
 * start, so it refuses content reloads; balance changes still apply. The tag is Core's
 * (`WoSCore.identity()`: env `WOS_SERVER_TAG` or `server.tag` in Core's config).
 */
object WebhookRules {

    private val NO_DASHES = Regex("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})")

    /**
     * True only on a server whose tag was set to `live`. A server without a tag is the
     * pre-network single server and takes every message, content reloads included.
     */
    fun refusesContent(identity: ServerIdentity): Boolean = !identity.takesContentReloads()

    /**
     * On an explicitly configured live server only non-content messages pass, `player_balance`,
     * `moderation` (a punishment was given or revoked), `chat_filter` (its words changed) and `player_reset` (a player's test progress was reset; live never gets it). Language
     * messages count as content. Off live everything passes.
     */
    fun accept(type: String, live: Boolean): Boolean {
        if (!live) return true
        // player_mail: "this player has new mail" (mail is player state, not content).
        // skin_signed: a Skin Library picture was signed; NPC looks on every server show it.
        return "player_balance" == type || "player_reset" == type || "player_mail" == type || "skin_signed" == type ||
            "moderation" == type || "chat_filter" == type
    }

    /**
     * Who made the change, from the message's `editor_uuid` (with or without dashes),
     * or null: a write made with the web service token (a seed script, the portal's server
     * side) has none, and its content must reload all the same.
     */
    fun editor(raw: String?): UUID? {
        if (raw.isNullOrBlank()) return null
        val s = if (raw.contains("-")) raw else withDashes(raw)
        return try {
            UUID.fromString(s)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** A uuid written without dashes, with them (8-4-4-4-12); anything else as it is. */
    fun withDashes(raw: String): String = raw.replaceFirst(NO_DASHES, "\$1-\$2-\$3-\$4-\$5")
}
