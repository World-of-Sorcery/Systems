package me.hektortm.wossystems.systems.cooldowns

import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.player.ApiWriter.Companion.seg
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.cooldowns.model.Cooldown
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.quests.QuestHooks
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import java.time.Instant
import java.util.UUID

/**
 * Cooldowns: definitions from `/v1/content/cooldowns`; each player's running
 * cooldowns live in their [PlayerSession].
 *
 * - **Global cooldowns** — scoped to a player and a cooldown id.
 * - **Local cooldowns** — additionally scoped to an [InteractionKey],
 *   so the same cooldown can run independently per location or NPC.
 *
 * Cooldowns that ran out while the player was offline are dropped silently when
 * their session loads (end interactions only fire for online players).
 */
class CooldownDAO(s: ApiServices) {
    /** A cooldown that has just run out and been removed. */
    data class Expired(val player: UUID, val cooldownId: String)

    private val sessions: PlayerSessions = s.sessions
    private val writer: ApiWriter = s.writer
    private val store: ContentStore<Cooldown> = s.content.register(
        ContentStore(
            "cooldowns", "Cooldown",
            ApiSource.flat(
                s.api, "/v1/content/cooldowns", "id",
                { j ->
                    Cooldown(
                        Json.str(j, "id"), Json.lng(j, "duration", 0),
                        Json.str(j, "start_interaction"), Json.str(j, "end_interaction"),
                    )
                },
                s.log,
            ),
        ),
    )

    init {
        sessions.onLoad { session ->
            collectExpired(session, session.cooldowns, false)
            collectExpired(session, session.localCooldowns, true)
        }
    }

    /** The cooldown definition, or `null` if no such cooldown is defined. */
    fun getCooldown(id: String?): Cooldown? = store.get(id)

    /** The cooldown's duration in seconds; `0` if not defined. */
    fun getCooldownDuration(id: String?): Long = store.get(id)?.duration ?: 0

    // ─── Start / remove ─────────────────────────────────────────────────────────

    /** Starts (or restarts) a global cooldown now. */
    fun giveCooldown(p: OfflinePlayer, id: String) {
        val now = Instant.now()
        sessions.get(p.uniqueId)?.cooldowns?.put(id, now)
        writer.put(path(p.uniqueId, id), body("started_at", now.toString()))
        QuestHooks.report(p.uniqueId, "cooldown", "started", mapOf("cooldown" to id))
    }

    /** Starts (or restarts) a cooldown scoped to one location/NPC now. */
    fun giveLocalCooldown(p: OfflinePlayer, id: String, key: InteractionKey?) {
        val now = Instant.now()
        val binding = key!!.key
        sessions.get(p.uniqueId)?.localCooldowns?.put(PlayerSession.localCooldownKey(id, binding), now)
        writer.put(localPath(p.uniqueId, id, binding), body("started_at", now.toString()))
        QuestHooks.report(p.uniqueId, "cooldown", "started", mapOf("cooldown" to id))
    }

    fun removeCooldown(p: OfflinePlayer, id: String) {
        sessions.get(p.uniqueId)?.cooldowns?.remove(id)
        writer.delete(path(p.uniqueId, id))
    }

    fun removeLocalCooldown(p: OfflinePlayer, id: String, key: InteractionKey?) {
        val binding = key!!.key
        sessions.get(p.uniqueId)?.localCooldowns?.remove(PlayerSession.localCooldownKey(id, binding))
        writer.delete(localPath(p.uniqueId, id, binding))
    }

    /**
     * The daily reset (00:00, request #7): drops the online players' `daily_*` cooldowns, global
     * and local, so they can be used again. The API clears the stored ones in the same reset
     * (StatsDAO.resetDailyStats posts it). End interactions don't run, as for stats and unlockables.
     */
    fun resetDailyCooldowns() {
        for (p in Bukkit.getOnlinePlayers()) {
            val s = sessions.get(p.uniqueId) ?: continue
            s.cooldowns.keys.removeIf { it.startsWith(DAILY) }
            // A local key starts with its cooldown id (PlayerSession.localCooldownKey).
            s.localCooldowns.keys.removeIf { it.startsWith(DAILY) }
        }
    }

    // ─── Queries ────────────────────────────────────────────────────────────────

    fun isCooldownActive(p: OfflinePlayer, id: String?): Boolean = getRemainingSeconds(p, id) != null

    fun isLocalCooldownActive(p: OfflinePlayer, id: String?, key: InteractionKey?): Boolean {
        if (id == null) return false
        val start = sessions.getOrFetch(p.uniqueId)?.localCooldowns?.get(PlayerSession.localCooldownKey(id, key!!.key))
        return start != null && remainingSeconds(start, id) > 0
    }

    /** Seconds left on the player's cooldown at one location / NPC, or `null` if it is not running. */
    fun getRemainingLocalSeconds(p: OfflinePlayer, id: String, key: InteractionKey?): Long? {
        val start = sessions.getOrFetch(p.uniqueId)?.localCooldowns?.get(PlayerSession.localCooldownKey(id, key!!.key)) ?: return null
        val remaining = remainingSeconds(start, id)
        return if (remaining > 0) remaining else null
    }

    /** Seconds left on the player's global cooldown, or `null` if it is not running. */
    fun getRemainingSeconds(p: OfflinePlayer, id: String?): Long? {
        if (id == null) return null
        val start = sessions.getOrFetch(p.uniqueId)?.cooldowns?.get(id) ?: return null
        val remaining = remainingSeconds(start, id)
        return if (remaining > 0) remaining else null
    }

    /**
     * Removes every run-out cooldown of the online players and returns them, so
     * the caller can fire their end interactions. Pure in-memory scan.
     */
    fun expireDue(online: Iterable<Player>): List<Expired> {
        val now = System.currentTimeMillis()
        var out: MutableList<Expired>? = null
        for (p in online) {
            val s = sessions.get(p.uniqueId) ?: continue
            if (s.cooldowns.isEmpty() && s.localCooldowns.isEmpty()) continue // most players: nothing running
            for (list in listOf(collectExpired(s, s.cooldowns, false, now), collectExpired(s, s.localCooldowns, true, now))) {
                if (list.isEmpty()) continue
                if (out == null) out = ArrayList()
                out.addAll(list)
            }
        }
        return out ?: emptyList()
    }

    // ─── helpers ────────────────────────────────────────────────────────────────

    /** Removes the run-out entries of `running` (and their saved rows) and returns them. */
    private fun collectExpired(
        s: PlayerSession,
        running: MutableMap<String, Instant>,
        local: Boolean,
        now: Long = System.currentTimeMillis(),
    ): List<Expired> {
        val due = CooldownRules.dueKeys(running, local, now) { getCooldownDuration(it) }
        if (due.isEmpty()) return emptyList()
        val out = ArrayList<Expired>(due.size)
        for (key in due) {
            if (running.remove(key) == null) continue // removed meanwhile (given or taken again)
            val id = CooldownRules.cooldownId(key, local)
            if (local) {
                writer.delete(localPath(s.uuid(), id, key.substring(id.length + 1)))
            } else {
                writer.delete(path(s.uuid(), id))
            }
            out.add(Expired(s.uuid(), id))
        }
        return out
    }

    private fun remainingSeconds(start: Instant, id: String): Long =
        CooldownRules.remainingSeconds(start, getCooldownDuration(id), System.currentTimeMillis())

    private companion object {
        /** The id prefix of cooldowns the daily reset clears, as for stats and unlockables. */
        const val DAILY = "daily_"

        fun path(uuid: UUID, id: String): String = "/v1/players/" + uuid + "/cooldowns/" + seg(id)

        fun localPath(uuid: UUID, id: String, key: String?): String = path(uuid, id) + "/local/" + seg(key)
    }
}
