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
import me.hektortm.wossystems.player.SharedState
import me.hektortm.wossystems.systems.quests.QuestHooks
import me.hektortm.wossystems.systems.unlockables.model.Unlockable
import me.hektortm.wossystems.util.IdRules
import me.hektortm.wossystems.util.Operations
import org.bukkit.OfflinePlayer
import java.util.UUID

/**
 * Unlockables: definitions (`/v1/content/unlockables`) and each player's
 * unlocks (in their [PlayerSession]). Unlocks are permanent or temporary;
 * temporary ones are cleared when the player leaves the network. Prefixes of the id add to that
 * ([IdRules]): `global_` ones are in [SharedState], unlocked for everyone.
 */
class UnlockableDAO(s: ApiServices, private val shared: SharedState) {
    private val sessions: PlayerSessions = s.sessions
    private val writer: ApiWriter = s.writer
    private val definitions: ContentStore<Unlockable> = s.content.register(
        ContentStore(
            "unlockables", "Unlockable",
            ApiSource.flat(s.api, "/v1/content/unlockables", "id", { j -> Unlockable(Json.str(j, "id"), Json.bool(j, "temp", false)) }, s.log),
        ),
    )

    fun unlockableExists(id: String?): Boolean = definitions.exists(id)

    /**
     * Whether the unlockable is one "has unlockable" does not count: ticked "temporary" in the
     * portal. A `temp_` one counts as unlocked while it lasts, so it isn't.
     */
    fun isTemp(id: String?): Boolean {
        if (definitions.get(id)?.isTemp != true) return false
        val rules = IdRules.of(id)
        return !rules.temp && !rules.global
    }

    /**
     * `GIVE` grants the unlockable (temp per its definition or prefix); `TAKE` revokes it.
     * `uuid` may only be null for a `global_` id.
     */
    fun modifyUnlockable(uuid: UUID?, id: String, action: Operations) {
        val rules = IdRules.of(id)
        if (rules.global) {
            if (action == Operations.GIVE) shared.unlock(id) else if (action == Operations.TAKE) shared.lock(id)
            return
        }
        val s = sessions.getOrFetch(uuid!!)
        val path = "/v1/players/" + uuid + "/unlockables/" + seg(id)
        when (action) {
            Operations.GIVE -> {
                val temp = isTemp(id)
                if (s != null) (if (temp) s.tempUnlocks else s.permanentUnlocks).add(id)
                writer.put(path, body("temp", temp || rules.temp))
                QuestHooks.report(uuid, "unlockable", "unlocked", mapOf("unlockable" to id))
            }
            Operations.TAKE -> if (rules.tempRemove) {
                // Kept in the API, out of sight until the visit ends. Not theirs (or taken already): nothing to do.
                if (s != null && s.permanentUnlocks.remove(id)) writer.put(path, body("temp", false, "hidden", true))
            } else {
                if (s != null) {
                    s.permanentUnlocks.remove(id)
                    s.tempUnlocks.remove(id)
                }
                writer.delete(path)
            }
            else -> {} // SET/RESET do not apply to unlockables
        }
    }

    /** The player left the network: their temporary unlockables and everything `temp_` goes, what was `tempremove_`d returns. */
    fun endVisit(uuid: UUID) {
        sessions.get(uuid)?.tempUnlocks?.clear()
        writer.delete(PlayerSessions.visitPath(uuid))
    }

    /** Whether the player holds the unlockable: for good, with `temp_` until they leave, or with `global_` like everyone. */
    fun getPlayerUnlockable(p: OfflinePlayer, id: String?): Boolean =
        when {
            id == null -> false
            IdRules.of(id).global -> shared.unlocked(id)
            else -> sessions.getOrFetch(p.uniqueId)?.permanentUnlocks?.contains(id) == true
        }

    /** Whether the player (null: the server, for a `global_` id) holds the unlockable in the way its definition gives it. */
    fun holds(p: OfflinePlayer?, id: String): Boolean =
        when {
            IdRules.of(id).global -> shared.unlocked(id)
            isTemp(id) -> getPlayerTempUnlockable(p!!, id)
            else -> getPlayerUnlockable(p!!, id)
        }

    /** Whether the player holds the unlockable temporarily. */
    fun getPlayerTempUnlockable(p: OfflinePlayer, id: String?): Boolean = id != null && sessions.getOrFetch(p.uniqueId)?.tempUnlocks?.contains(id) == true
}
