package me.hektortm.wossystems.player

import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.player.ApiWriter.Companion.seg
import me.hektortm.wossystems.util.IdRules
import me.hektortm.wossystems.util.IdRules.Period
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.logging.Logger

/**
 * What the ids with the prefix `global_` hold: one stat value, unlockable or cooldown for the
 * whole realm instead of one per player. The API has the truth (`/v1/server/shared`); this
 * is the copy every read uses. A change here is made in the copy at once and sent to the API; the
 * changes of the realm's other servers arrive with [refresh] (every few seconds, and at once when
 * a server says so over the network, see [NetworkShared]).
 *
 * Cooldowns are keyed like a session's: the id, or [PlayerSession.localCooldownKey].
 *
 * @param read GETs a path of the API (blocking)
 */
class SharedState(private val read: (String) -> JsonObject, private val writer: ApiWriter, private val log: Logger) {

    private val stats: MutableMap<String, Long> = ConcurrentHashMap()
    private val unlocks: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val cooldowns: MutableMap<String, Instant> = ConcurrentHashMap()

    /** Counts the changes made here: a read that a change overtook is thrown away. */
    private val changes = AtomicLong()

    /** Told after another player's or server's change too (any thread): a stat's new value, an unlockable given. */
    @Volatile
    var onStat: (String, Long) -> Unit = { _, _ -> }

    @Volatile
    var onUnlock: (String) -> Unit = {}

    /** Told once an unlockable or cooldown change has reached the API (write thread). */
    @Volatile
    var onSaved: () -> Unit = {}

    // ─── Stats ──────────────────────────────────────────────────────────────────

    fun stat(id: String): Long = stats.getOrDefault(id, 0L)

    /** Sets the value (staff's set and reset). */
    fun setStat(id: String, value: Long) {
        changes.incrementAndGet()
        stats[id] = value
        writer.put("$PATH/stats/" + seg(id), body("value", value))
        onStat(id, value)
    }

    /**
     * Adds `delta`; `value` is what that gives here until the API answers with the realm's value.
     *
     * @param by the player it came from: the API counts how much each one added, which is what a
     *           leaderboard on the stat ranks. Null: the server itself
     */
    fun addStat(id: String, delta: Long, value: Long, by: UUID?) {
        changes.incrementAndGet()
        stats[id] = value
        // Before the write: its answer comes on the write thread, and must not be told first.
        onStat(id, value)
        val change = changes.incrementAndGet() // again: onStat may have made changes of its own
        writer.post("$PATH/stats/" + seg(id) + "/delta", if (by == null) body("delta", delta) else body("delta", delta, "by", by.toString())) { answer ->
            if (answer == null || !answer.isJsonObject || changes.get() != change) return@post // a later answer or read has it
            val now = Json.lng(answer.asJsonObject, "value", value)
            if (stats.put(id, now) != now) onStat(id, now)
        }
    }

    /** The API has cleared the stat (a leaderboard on it ended or was reset). */
    fun forgetStat(id: String) {
        changes.incrementAndGet()
        stats.remove(id)
    }

    // ─── Unlockables ────────────────────────────────────────────────────────────

    fun unlocked(id: String): Boolean = unlocks.contains(id)

    fun unlock(id: String) {
        changes.incrementAndGet()
        val new = unlocks.add(id)
        writer.put("$PATH/unlockables/" + seg(id), null)
        writer.afterWrites { onSaved() }
        if (new) onUnlock(id)
    }

    fun lock(id: String) {
        changes.incrementAndGet()
        unlocks.remove(id)
        writer.delete("$PATH/unlockables/" + seg(id))
        writer.afterWrites { onSaved() }
    }

    // ─── Cooldowns ──────────────────────────────────────────────────────────────

    fun cooldown(key: String): Instant? = cooldowns[key]

    fun startCooldown(id: String, binding: String?) {
        changes.incrementAndGet()
        // In ms: the API compares this start when the cooldown runs out, and stores no nanoseconds.
        val start = Instant.now().truncatedTo(ChronoUnit.MILLIS)
        cooldowns[key(id, binding)] = start
        writer.put("$PATH/cooldowns/" + seg(id), body("started_at", start.toString(), "key", binding ?: ""))
        writer.afterWrites { onSaved() }
    }

    fun removeCooldown(id: String, binding: String?) {
        changes.incrementAndGet()
        cooldowns.remove(key(id, binding))
        writer.delete("$PATH/cooldowns/" + seg(id) + "?key=" + seg(binding ?: ""))
        writer.afterWrites { onSaved() }
    }

    /**
     * Removes the cooldowns that ran out and gives their ids. Only the server that runs the
     * realm's scheduled work asks, so each end happens once; on the others a run-out cooldown
     * just counts as over until the next read.
     *
     * @param remaining the seconds left of a cooldown id started at a moment (0 or less: ran out)
     */
    fun expire(remaining: (String, Instant) -> Long): List<String> {
        if (cooldowns.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for ((key, start) in cooldowns) {
            val id = key.substringBefore(SEPARATOR)
            if (remaining(id, start) > 0) continue
            if (!cooldowns.remove(key, start)) continue // started again meanwhile
            changes.incrementAndGet()
            val binding = key.substringAfter(SEPARATOR, "")
            writer.delete("$PATH/cooldowns/" + seg(id) + "?key=" + seg(binding) + "&started_at=" + seg(start))
            out.add(id)
        }
        return out
    }

    // ─── Loading ────────────────────────────────────────────────────────────────

    /** Drops what the reset of `periods` clears (the API clears the stored side). */
    fun clear(periods: Collection<Period>) {
        changes.incrementAndGet()
        stats.keys.removeIf { IdRules.of(it).period in periods }
        unlocks.removeIf { IdRules.of(it).period in periods }
        cooldowns.keys.removeIf { IdRules.of(it).period in periods }
    }

    /** Reads everything once every write made so far is through. */
    fun refresh() {
        val before = changes.get()
        writer.afterWrites { load(before) }
    }

    /** Reads everything (blocking). A change made here since `before` wins: the next read brings the rest. */
    fun load(before: Long = changes.get()) {
        val json = try {
            read(PATH)
        } catch (e: ApiException) {
            log.warning("[Shared] could not read the global_ values: " + e.message)
            return
        }
        if (changes.get() == before) apply(json)
    }

    private fun apply(json: JsonObject) {
        val newStats = Json.array(json, "stats").associate { it.asJsonObject.let { s -> Json.str(s, "stat_id")!! to Json.lng(s, "value", 0) } }
        val newUnlocks = Json.strings(json, "unlockables").toSet()
        val newCooldowns = Json.array(json, "cooldowns").associate {
            val c = it.asJsonObject
            key(Json.str(c, "cooldown_id")!!, Json.str(c, "interaction_key")) to Instant.parse(Json.str(c, "started_at"))
        }
        val changedStats = newStats.filter { (id, value) -> stats[id] != value }
        val given = newUnlocks - unlocks
        stats.keys.retainAll(newStats.keys)
        stats.putAll(newStats)
        unlocks.retainAll(newUnlocks)
        unlocks.addAll(newUnlocks)
        cooldowns.keys.retainAll(newCooldowns.keys)
        cooldowns.putAll(newCooldowns)
        changedStats.forEach { (id, value) -> onStat(id, value) }
        given.forEach { onUnlock(it) }
    }

    private companion object {
        const val PATH = "/v1/server/shared"
        const val SEPARATOR = '\u0000'

        fun key(id: String, binding: String?): String = if (binding.isNullOrEmpty()) id else PlayerSession.localCooldownKey(id, binding)
    }
}
