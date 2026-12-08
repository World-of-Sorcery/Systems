package me.hektortm.wossystems.systems.unlockables

import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.player.ApiWriter.Companion.seg
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.quests.QuestHooks
import me.hektortm.wossystems.systems.unlockables.model.Unlockable
import me.hektortm.wossystems.util.Operations
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import java.util.UUID

/**
 * Unlockables: definitions (`/v1/content/unlockables`) and each player's
 * unlocks (in their [PlayerSession]). Unlocks are permanent or temporary;
 * temporary ones are cleared when the player quits and `daily_*` ones at
 * the daily reset.
 */
class UnlockableDAO(s: ApiServices) {
    private val sessions: PlayerSessions = s.sessions
    private val writer: ApiWriter = s.writer
    private val definitions: ContentStore<Unlockable> = s.content.register(
        ContentStore(
            "unlockables", "Unlockable",
            ApiSource.flat(s.api, "/v1/content/unlockables", "id", { j -> Unlockable(Json.str(j, "id"), Json.bool(j, "temp", false)) }, s.log),
        ),
    )

    fun unlockableExists(id: String?): Boolean = definitions.exists(id)

    /** Whether the unlockable is temporary; `false` if unknown. */
    fun isTemp(id: String?): Boolean = definitions.get(id)?.isTemp == true

    /** `GIVE` grants the unlockable (temp per its definition); `TAKE` revokes it. */
    fun modifyUnlockable(uuid: UUID, id: String, action: Operations) {
        val s = sessions.getOrFetch(uuid)
        val path = "/v1/players/" + uuid + "/unlockables/" + seg(id)
        when (action) {
            Operations.GIVE -> {
                val temp = isTemp(id)
                if (s != null) (if (temp) s.tempUnlocks else s.permanentUnlocks).add(id)
                writer.put(path, body("temp", temp))
                QuestHooks.report(uuid, "unlockable", "unlocked", mapOf("unlockable" to id))
            }
            Operations.TAKE -> {
                if (s != null) {
                    s.permanentUnlocks.remove(id)
                    s.tempUnlocks.remove(id)
                }
                writer.delete(path)
            }
            else -> {} // SET/RESET do not apply to unlockables
        }
    }

    /** Removes all temporary unlockables of the player (on quit). */
    fun removeAllTemps(uuid: UUID) {
        sessions.get(uuid)?.tempUnlocks?.clear()
        writer.delete("/v1/players/$uuid/unlockables?temp=true")
    }

    /**
     * Clears the online players' cached `daily_*` unlockables. The database side is reset
     * by the one `POST /v1/server/daily-reset` that `StatsDAO.resetDailyStats` sends
     * (it covers stats and unlockables of the realm), so this posts nothing.
     */
    fun resetDailyUnlockables() {
        for (p in Bukkit.getOnlinePlayers()) {
            val s = sessions.get(p.uniqueId) ?: continue
            s.permanentUnlocks.removeIf { it.startsWith("daily_") }
            s.tempUnlocks.removeIf { it.startsWith("daily_") }
        }
    }

    /** Whether the player holds the unlockable permanently. */
    fun getPlayerUnlockable(p: OfflinePlayer, id: String?): Boolean = id != null && sessions.getOrFetch(p.uniqueId)?.permanentUnlocks?.contains(id) == true

    /** Whether the player holds the unlockable temporarily. */
    fun getPlayerTempUnlockable(p: OfflinePlayer, id: String?): Boolean = id != null && sessions.getOrFetch(p.uniqueId)?.tempUnlocks?.contains(id) == true
}
