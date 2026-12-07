package me.hektortm.wossystems.systems.stats

import com.google.gson.JsonElement
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.job.JobRules
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.player.ApiWriter.Companion.seg
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.quests.QuestHooks
import me.hektortm.wossystems.systems.stats.model.GlobalStat
import me.hektortm.wossystems.systems.stats.model.Stat
import me.hektortm.wossystems.util.Operations
import org.bukkit.Bukkit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger

/**
 * Stats: definitions (`/v1/content/stats`, `/globalstats`), each
 * player's stat values (in their [PlayerSession]) and the server-wide
 * global stat values. Player stat values are computed in memory and the
 * resulting absolute value is persisted, so a replayed write can never
 * double-count. Global stats are shared by every server of a realm: a give or
 * take is sent as a delta (see [modifyGlobalStatValue]).
 */
class StatsDAO(s: ApiServices) {
    private val globalValues = ConcurrentHashMap<String, Long>()
    private val sessions: PlayerSessions = s.sessions
    private val writer: ApiWriter = s.writer
    private val log: Logger = s.log
    private val statDefinitions: ContentStore<Stat> = s.content.register(
        ContentStore(
            "stats", "Stat",
            ApiSource.flat(s.api, "/v1/content/stats", "id", { j -> Stat(Json.str(j, "id"), Json.lng(j, "max", 0), Json.bool(j, "capped", false)) }, log),
        ),
    )
    private val globalStatDefinitions: ContentStore<GlobalStat> = s.content.register(
        ContentStore(
            "globalstats", "Global Stat",
            ApiSource.flat(
                s.api, "/v1/content/globalstats", "id",
                { j -> GlobalStat(Json.str(j, "id"), Json.lng(j, "value", 0), Json.lng(j, "max", 0), Json.bool(j, "capped", false)) },
                log,
            ),
        )
            // The API's value (this server's realm) is the truth: every (re)load takes it over.
            // Between loads each give / take stores the value its delta answer returns.
            .onChange { store -> store.all().forEach { g -> globalValues[g.id!!] = g.value } },
    )

    // ─── Player stats ───────────────────────────────────────────────────────────

    fun getPlayerStatValue(uuid: UUID, statId: String): Long = sessions.getOrFetch(uuid)?.stats?.getOrDefault(statId, 0L) ?: 0

    fun isStatLimitReached(uuid: UUID, statId: String): Boolean {
        val stat = statDefinitions.get(statId)
        if (stat == null || !stat.capped) return false
        return getPlayerStatValue(uuid, statId) >= stat.max
    }

    fun modifyPlayerStat(uuid: UUID, statId: String, amount: Long, operation: Operations) {
        val stat = statDefinitions.get(statId)
        val max = if (stat != null && stat.capped) stat.max else Long.MAX_VALUE
        val s = sessions.getOrFetch(uuid)
        if (s == null) {
            log.warning("[Stats] cannot modify $statId for unknown player $uuid")
            return
        }
        val value = s.stats.compute(statId) { _, current -> apply(current ?: 0, amount, operation, max) }!!
        writer.put("/v1/players/" + uuid + "/stats/" + seg(statId), body("value", value))
        QuestHooks.report(uuid, "stat", "reached", mapOf("stat" to statId, "value" to value.toString()))
    }

    /** Clears every `daily_*` stat and unlockable for all players. */
    fun resetDailyStats() {
        for (s in onlineSessions()) s.stats.keys.removeIf { it.startsWith("daily_") }
        // One API call resets stats AND unlockables of this server's realm, so only this
        // method posts; UnlockableDAO.resetDailyUnlockables just clears its cache.
        if (JobRules.runsScheduled()) writer.post("/v1/server/daily-reset", null)
    }

    // ─── Global stats ───────────────────────────────────────────────────────────

    fun getGlobalStatValue(statId: String): Long = globalValues.getOrDefault(statId, 0L)

    fun isGlobalStatLimitReached(statId: String): Boolean {
        val stat = globalStatDefinitions.get(statId)
        if (stat == null || !stat.capped) return false
        return getGlobalStatValue(statId) >= stat.max
    }

    /**
     * Give and take go to the API as a delta (`POST …/delta`, added atomically in this
     * server's realm), so the servers of one realm never overwrite each other's changes; the
     * answer is the realm's new value, which replaces the cached one. Set and reset are
     * explicit staff actions and stay an absolute PUT. The cache is updated at once as well,
     * so a read right after the change sees it.
     */
    fun modifyGlobalStatValue(statId: String, amount: Long, operation: Operations) {
        val stat = globalStatDefinitions.get(statId)
        val max = if (stat != null && stat.capped) stat.max else Long.MAX_VALUE
        val value = globalValues.compute(statId) { _, current -> apply(current ?: 0, amount, operation, max) }!!
        val delta = deltaOf(operation, amount)
        if (delta == null) {
            writer.put("/v1/server/globalstats/" + seg(statId), body("value", value))
        } else {
            writer.post("/v1/server/globalstats/" + seg(statId) + "/delta", body("delta", delta)) { answer -> storeAnswer(globalValues, statId, answer) }
        }
    }

    // ─── Definitions ────────────────────────────────────────────────────────────

    fun getAllStats(): Map<String, Stat> = statDefinitions.asMap()

    fun getAllGlobalStats(): Map<String, GlobalStat> = globalStatDefinitions.asMap()

    /** Force-refresh stat definitions from the API. Blocking — call off the main thread. */
    fun reloadStatDefinitions() {
        try {
            statDefinitions.preload()
            globalStatDefinitions.preload()
        } catch (e: ApiException) {
            log.severe("[Stats] reloading definitions failed: " + e.message)
        }
    }

    private fun onlineSessions(): List<PlayerSession> = Bukkit.getOnlinePlayers().mapNotNull { sessions.get(it.uniqueId) }

    companion object {
        /** The delta a give / take sends; null for set and reset (absolute). */
        @JvmStatic
        fun deltaOf(operation: Operations, amount: Long): Long? =
            when (operation) {
                Operations.GIVE -> amount
                Operations.TAKE -> -amount
                Operations.SET, Operations.RESET -> null
            }

        /** Puts the realm's value from a delta answer (`{"value": n}`) into the cache; anything else is ignored. */
        @JvmStatic
        fun storeAnswer(cache: MutableMap<String, Long>, statId: String, answer: JsonElement?) {
            if (answer == null || !answer.isJsonObject) return
            val v = answer.asJsonObject.get("value")
            if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isNumber) cache[statId] = v.asLong
        }

        private fun apply(current: Long, amount: Long, operation: Operations, max: Long): Long =
            when (operation) {
                Operations.GIVE -> minOf(current + amount, max)
                Operations.TAKE -> maxOf(0L, current - amount)
                Operations.SET -> amount
                Operations.RESET -> 0L
            }
    }
}
