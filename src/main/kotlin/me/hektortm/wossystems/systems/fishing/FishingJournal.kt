package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.player.ApiWriter.Companion.seg
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.fishing.model.JournalEntry
import org.bukkit.entity.Player
import java.util.UUID

/**
 * The fishing journal: per player and catch, how many were caught and the best size. It lives in the
 * player's session ([me.hektortm.wossystems.player.PlayerSession.fishing]) and every change is written to
 * the API as absolute values (`PUT /v1/players/{uuid}/fishing/{fishId}`); the API only lets them grow.
 */
class FishingJournal(private val sessions: PlayerSessions, private val writer: ApiWriter) {

    /**
     * Counts `amount` more of the catch (and keeps the biggest size). Returns whether it was the
     * player's first of this catch. Without a loaded session nothing is recorded and it answers false.
     */
    fun record(p: Player, fishId: String, amount: Int, size: Double?): Boolean {
        val session = sessions.get(p.uniqueId) ?: return false
        val old = session.fishing[fishId]
        val entry = merged(old, amount, size)
        session.fishing[fishId] = entry
        writer.put(path(p.uniqueId, fishId), body("caught", entry.caught, "best_size", entry.bestSize))
        return old == null
    }

    /** The journal of an online player (empty when there is no session). */
    fun entries(uuid: UUID): Map<String, JournalEntry> = sessions.get(uuid)?.fishing?.toMap() ?: emptyMap()

    /** Clears one catch's entry, or the whole journal when `fishId` is null (staff). */
    fun reset(uuid: UUID, fishId: String?) {
        val session = sessions.get(uuid)
        if (fishId == null) {
            session?.fishing?.clear()
            writer.delete("/v1/players/$uuid/fishing")
        } else {
            session?.fishing?.remove(fishId)
            writer.delete(path(uuid, fishId))
        }
    }

    private fun path(uuid: UUID, fishId: String) = "/v1/players/$uuid/fishing/${seg(fishId)}"

    companion object {
        /** The entry after a catch: the count grows by `amount`, the best size only grows. */
        fun merged(old: JournalEntry?, amount: Int, size: Double?): JournalEntry {
            val best = when {
                size == null -> old?.bestSize
                old?.bestSize == null -> size
                else -> maxOf(old.bestSize, size)
            }
            return JournalEntry((old?.caught ?: 0) + amount, best)
        }
    }
}
