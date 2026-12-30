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
import me.hektortm.wossystems.player.SharedState
import me.hektortm.wossystems.systems.cooldowns.model.Cooldown
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.quests.QuestHooks
import me.hektortm.wossystems.util.IdRules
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
 * Prefixes of the id add to that ([IdRules]): a `global_` cooldown is the server's, not a
 * player's: it runs for everyone at once, is in [SharedState] and needs no player here; a `present_` one only runs while the player is online, so the time it has run
 * is saved with it ([savePresent]).
 *
 * Cooldowns that ran out while the player was offline are dropped silently when
 * their session loads (end interactions only fire for online players).
 */
class CooldownDAO(s: ApiServices, private val shared: SharedState) {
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

    /** Starts (or restarts) a cooldown now. `p` may only be null for a `global_` id. */
    fun giveCooldown(p: OfflinePlayer?, id: String) {
        if (IdRules.of(id).global) {
            shared.startCooldown(id, null)
            reportStarted(id)
            return
        }
        val now = Instant.now()
        sessions.get(p!!.uniqueId)?.cooldowns?.put(id, now)
        writer.put(path(p.uniqueId, id), startBody(id, now))
        QuestHooks.report(p.uniqueId, "cooldown", "started", mapOf("cooldown" to id))
    }

    /** Starts (or restarts) a cooldown scoped to one location/NPC now. `p` may only be null for a `global_` id. */
    fun giveLocalCooldown(p: OfflinePlayer?, id: String, key: InteractionKey?) {
        val binding = key!!.key
        if (IdRules.of(id).global) {
            shared.startCooldown(id, binding)
            reportStarted(id)
            return
        }
        val now = Instant.now()
        sessions.get(p!!.uniqueId)?.localCooldowns?.put(PlayerSession.localCooldownKey(id, binding), now)
        writer.put(localPath(p.uniqueId, id, binding), startBody(id, now))
        QuestHooks.report(p.uniqueId, "cooldown", "started", mapOf("cooldown" to id))
    }

    /** The server's own cooldown started: it did for every player here. */
    private fun reportStarted(id: String) {
        for (uuid in sessions.onlineIds()) QuestHooks.report(uuid, "cooldown", "started", mapOf("cooldown" to id))
    }

    /** `p` may only be null for a `global_` id. */
    fun removeCooldown(p: OfflinePlayer?, id: String) {
        if (IdRules.of(id).global) {
            shared.removeCooldown(id, null)
            return
        }
        sessions.get(p!!.uniqueId)?.cooldowns?.remove(id)
        writer.delete(path(p.uniqueId, id))
    }

    fun removeLocalCooldown(p: OfflinePlayer, id: String, key: InteractionKey?) {
        val binding = key!!.key
        if (IdRules.of(id).global) {
            shared.removeCooldown(id, binding)
            return
        }
        sessions.get(p.uniqueId)?.localCooldowns?.remove(PlayerSession.localCooldownKey(id, binding))
        writer.delete(localPath(p.uniqueId, id, binding))
    }

    /**
     * Saves how long the player's `present_` cooldowns have run: when they leave this server, and
     * every few minutes so a crash costs little.
     */
    fun savePresent(uuid: UUID) {
        val s = sessions.get(uuid) ?: return
        val now = Instant.now()
        for ((id, start) in s.cooldowns) {
            if (IdRules.of(id).present) writer.put(path(uuid, id), presentBody(start, now))
        }
        for ((key, start) in s.localCooldowns) {
            val id = CooldownRules.cooldownId(key, true)
            if (IdRules.of(id).present) writer.put(localPath(uuid, id, key.substring(id.length + 1)), presentBody(start, now))
        }
    }

    // ─── Queries ────────────────────────────────────────────────────────────────

    fun isCooldownActive(p: OfflinePlayer, id: String?): Boolean = getRemainingSeconds(p, id) != null

    fun isLocalCooldownActive(p: OfflinePlayer, id: String?, key: InteractionKey?): Boolean {
        if (id == null) return false
        return getRemainingLocalSeconds(p, id, key) != null
    }

    /** Whether a `global_` cooldown runs, everywhere or at one location / NPC. */
    fun isSharedRunning(id: String, key: InteractionKey?): Boolean {
        val start = shared.cooldown(if (key == null) id else PlayerSession.localCooldownKey(id, key.key)) ?: return false
        return remainingSeconds(start, id) > 0
    }

    /** Seconds left on the player's cooldown at one location / NPC, or `null` if it is not running. */
    fun getRemainingLocalSeconds(p: OfflinePlayer, id: String, key: InteractionKey?): Long? {
        val local = PlayerSession.localCooldownKey(id, key!!.key)
        val start = (if (IdRules.of(id).global) shared.cooldown(local) else sessions.getOrFetch(p.uniqueId)?.localCooldowns?.get(local)) ?: return null
        val remaining = remainingSeconds(start, id)
        return if (remaining > 0) remaining else null
    }

    /** Seconds left on the cooldown, or `null` if it is not running. `p` may only be null for a `global_` id. */
    fun getRemainingSeconds(p: OfflinePlayer?, id: String?): Long? {
        if (id == null) return null
        val start = (if (IdRules.of(id).global) shared.cooldown(id) else sessions.getOrFetch(p!!.uniqueId)?.cooldowns?.get(id)) ?: return null
        val remaining = remainingSeconds(start, id)
        return if (remaining > 0) remaining else null
    }

    /**
     * Removes every run-out cooldown of the online players and returns them, so
     * the caller can fire their end interactions. Pure in-memory scan. For `global_`
     * ones see [expireShared].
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

    /**
     * Removes every run-out `global_` cooldown and gives the ids. Only for the server that runs the
     * realm's scheduled work ([me.hektortm.wossystems.job.JobRules]).
     */
    fun expireShared(): List<String> = shared.expire { id, start -> remainingSeconds(start, id) }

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
        fun startBody(id: String, now: Instant): Any =
            if (IdRules.of(id).present) presentBody(now, now) else body("started_at", now.toString())

        /** A `present_` cooldown: how long it has run counts, not when it started. */
        fun presentBody(start: Instant, now: Instant): Any =
            body("started_at", start.toString(), "online_ms", maxOf(0, now.toEpochMilli() - start.toEpochMilli()))

        fun path(uuid: UUID, id: String): String = "/v1/players/" + uuid + "/cooldowns/" + seg(id)

        fun localPath(uuid: UUID, id: String, key: String?): String = path(uuid, id) + "/local/" + seg(key)
    }
}
