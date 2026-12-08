package me.hektortm.wossystems.systems.profiles

import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSessions
import java.util.SortedMap
import java.util.TreeMap
import java.util.UUID

/**
 * Profile dialog data — the "about me" bio and the showcased custom items —
 * kept in the player's [PlayerSession]. Bio changes are partial
 * `PUT profile` writes; each showcase slot is its own resource.
 */
class ProfileDAO(s: ApiServices) {
    private val sessions: PlayerSessions = s.sessions
    private val writer: ApiWriter = s.writer

    /** The bio, or `null` if unset or blank. */
    fun getBio(uuid: UUID): String? {
        val bio = sessions.getOrFetch(uuid)?.bio()
        return if (bio.isNullOrBlank()) null else bio
    }

    /** Sets the bio; blank clears it (stored as an empty string). */
    fun setBio(uuid: UUID, bio: String?) {
        val value = bio?.trim() ?: ""
        sessions.get(uuid)?.setBio(value)
        writer.put(path(uuid), body("bio", value))
    }

    /** Showcased citem ids by slot, in slot order. */
    fun getShowcase(uuid: UUID): SortedMap<Int, String> {
        val s = sessions.getOrFetch(uuid) ?: return TreeMap()
        return TreeMap(s.showcase)
    }

    fun setShowcaseSlot(uuid: UUID, slot: Int, citemId: String) {
        sessions.get(uuid)?.showcase?.put(slot, citemId)
        writer.put(showcasePath(uuid, slot), body("citem_id", citemId))
    }

    fun clearShowcaseSlot(uuid: UUID, slot: Int) {
        sessions.get(uuid)?.showcase?.remove(slot)
        writer.delete(showcasePath(uuid, slot))
    }

    private companion object {
        fun path(uuid: UUID): String = "/v1/players/$uuid/profile"

        fun showcasePath(uuid: UUID, slot: Int): String = "/v1/players/$uuid/showcase/$slot"
    }
}
