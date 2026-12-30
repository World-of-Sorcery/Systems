package me.hektortm.wossystems.player

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import me.hektortm.wossystems.systems.fishing.model.JournalEntry
import me.hektortm.wossystems.systems.moderation.ModerationEntry
import me.hektortm.wossystems.util.IdRules
import java.time.Instant
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Everything the plugin keeps in memory for one player, loaded from wos-api in a
 * single call (`GET /v1/players/{uuid}/session`) when the player logs in.
 *
 * The DAOs read and mutate these collections directly (they are concurrent)
 * and mirror every change to the API through [ApiWriter]. The session is
 * the source of truth while the player is online.
 */
class PlayerSession(private val uuid: UUID, private val username: String?) {

    /** A cosmetic the player owns. */
    data class OwnedCosmetic(val id: String?, val type: CosmeticType, val obtainedAt: String?)

    val balances: MutableMap<String, Long> = ConcurrentHashMap()
    val stats: MutableMap<String, Long> = ConcurrentHashMap()

    /** Also holds the ones with the prefix `temp_`: those count as unlocked until the player leaves. */
    val permanentUnlocks: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Unlockables ticked "temporary" in the portal. */
    val tempUnlocks: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Owned cosmetics keyed by [cosmeticKey]. */
    val cosmetics: MutableMap<String, OwnedCosmetic> = ConcurrentHashMap()
    val equippedCosmetics: MutableMap<CosmeticType, String> = ConcurrentHashMap()

    /**
     * Global cooldown id → start. A `present_` cooldown's start is moved forward by the time the
     * player was away, so every cooldown runs out at its start plus its duration.
     */
    val cooldowns: MutableMap<String, Instant> = ConcurrentHashMap()

    /** [localCooldownKey] → start. */
    val localCooldowns: MutableMap<String, Instant> = ConcurrentHashMap()

    /** Running timer id → start (saved, dropped once older than the timer's max duration). */
    val timers: MutableMap<String, Instant> = ConcurrentHashMap()

    /** Timer id → the player's best time in ms in this realm. */
    val timerBests: MutableMap<String, Long> = ConcurrentHashMap()

    /** Fishing journal: catch id → how many were caught and the best size (this realm). */
    val fishing: MutableMap<String, JournalEntry> = ConcurrentHashMap()

    /** Timer id → the time in ms of the run that stopped last (`{timers.last:<id>}`); not saved. */
    val lastRuns: MutableMap<String, Long> = ConcurrentHashMap()

    /** Quest id → the quest engine's saved state document. */
    val quests: MutableMap<String, JsonObject> = ConcurrentHashMap()
    val completedQuests: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Profile showcase: slot index → citem id. */
    val showcase: MutableMap<Int, String> = ConcurrentHashMap()

    /** The session's magic (null: none written yet in this realm) and known spells (magic spec §4); read by MagicPlayers at load. */
    var magic: JsonObject? = null
    val spells: MutableList<String> = CopyOnWriteArrayList()

    /** Level and XP per known spell ({id: {level, xp}}; null from an older API). */
    var spellProgress: JsonObject? = null

    /** The ban and mute given last, also once they have run out: ask [activeBan] and [activeMute]. */
    @Volatile
    var ban: ModerationEntry? = null

    @Volatile
    var mute: ModerationEntry? = null

    /** Warnings the player has not confirmed, oldest first. */
    val warnings: MutableList<ModerationEntry> = CopyOnWriteArrayList()

    @Volatile
    private var nickname: String? = null

    @Volatile
    private var bio: String? = null

    fun uuid(): UUID = uuid

    fun username(): String? = username

    fun activeBan(now: Instant): ModerationEntry? = ban?.takeIf { it.activeAt(now) }

    fun activeMute(now: Instant): ModerationEntry? = mute?.takeIf { it.activeAt(now) }

    /** Drops what the reset of `periods` clears: the ids with their prefix. */
    fun clear(periods: Collection<IdRules.Period>) {
        // A local cooldown's key starts with its cooldown id, so it is read the same way.
        for (ids in listOf(stats.keys, permanentUnlocks, tempUnlocks, cooldowns.keys, localCooldowns.keys)) {
            ids.removeIf { IdRules.of(it).period in periods }
        }
    }

    fun nickname(): String? = nickname

    fun setNickname(nickname: String?) {
        this.nickname = nickname
    }

    /** The profile "about me" text; `null` if never set. */
    fun bio(): String? = bio

    fun setBio(bio: String?) {
        this.bio = bio
    }

    companion object {
        fun cosmeticKey(type: CosmeticType, id: String?): String = type.name + ":" + id

        fun localCooldownKey(cooldownId: String?, interactionKey: String?): String = cooldownId + "\u0000" + interactionKey

        /** Builds a session from the API's session document. */
        fun fromJson(json: JsonObject): PlayerSession {
            val player = Json.`object`(json, "player")
            val s = PlayerSession(UUID.fromString(Json.str(player, "uuid")), Json.str(player, "username"))

            for (b in objects(json, "balances")) s.balances[Json.str(b, "currency")!!] = Json.lng(b, "amount", 0)
            for (st in objects(json, "stats")) s.stats[Json.str(st, "stat_id")!!] = Json.lng(st, "value", 0)
            for (u in objects(json, "unlockables")) {
                if (Json.bool(u, "hidden", false)) continue // taken away until the player rejoins (tempremove_)
                val id = Json.str(u, "unlockable_id")!!
                (if (Json.bool(u, "temp", false) && !IdRules.of(id).temp) s.tempUnlocks else s.permanentUnlocks).add(id)
            }
            for (c in objects(json, "cosmetics")) {
                val type = try {
                    CosmeticType.valueOf(Json.str(c, "cosmetic_type")!!.uppercase(Locale.ROOT))
                } catch (e: IllegalArgumentException) {
                    continue // a type this plugin version does not know
                }
                val id = Json.str(c, "cosmetic_id")
                s.cosmetics[cosmeticKey(type, id)] = OwnedCosmetic(id, type, Json.str(c, "obtained_at"))
                if (Json.bool(c, "equipped", false)) s.equippedCosmetics[type] = id!!
            }
            s.nickname = Json.str(json, "nickname")
            for (c in objects(json, "cooldowns")) {
                val id = Json.str(c, "cooldown_id")!!
                s.cooldowns[id] = cooldownStart(id, c)
            }
            for (t in objects(json, "timers")) {
                s.timers[Json.str(t, "timer_id")!!] = Instant.parse(Json.str(t, "started_at"))
            }
            for (t in objects(json, "timer_bests")) s.timerBests[Json.str(t, "timer_id")!!] = Json.lng(t, "best_ms", 0)
            for (f in objects(json, "fishing")) {
                val fishId = Json.str(f, "fish_id") ?: continue
                s.fishing[fishId] = JournalEntry(Json.integer(f, "caught", 0), Json.field(f, "best_size")?.asDouble)
            }
            for (c in objects(json, "local_cooldowns")) {
                val id = Json.str(c, "cooldown_id")!!
                s.localCooldowns[localCooldownKey(id, Json.str(c, "interaction_key"))] = cooldownStart(id, c)
            }
            val p = Json.`object`(json, "profile")
            s.bio = Json.str(p, "bio")
            for (c in objects(json, "showcase")) s.showcase[Json.integer(c, "slot", 0)] = Json.str(c, "citem_id")!!
            for (q in objects(json, "quests")) s.quests[Json.str(q, "quest_id")!!] = q
            for (q in Json.array(json, "completed_quests")) s.completedQuests.add(q.asString)
            val magic = Json.field(json, "magic")
            if (magic != null && magic.isJsonObject) s.magic = magic.asJsonObject
            s.spells.addAll(Json.strings(json, "spells"))
            val progress = Json.field(json, "spell_progress")
            if (progress != null && progress.isJsonObject) s.spellProgress = progress.asJsonObject
            val moderation = Json.`object`(json, "moderation")
            s.ban = Json.field(moderation, "ban")?.let { ModerationEntry.fromJson(it.asJsonObject) }
            s.mute = Json.field(moderation, "mute")?.let { ModerationEntry.fromJson(it.asJsonObject) }
            s.warnings.addAll(objects(moderation, "warnings").mapNotNull(ModerationEntry::fromJson))
            return s
        }

        /** When the cooldown started; a `present_` one as if it had run without a break until now. */
        private fun cooldownStart(id: String, cooldown: JsonObject): Instant =
            if (IdRules.of(id).present) Instant.now().minusMillis(Json.lng(cooldown, "online_ms", 0))
            else Instant.parse(Json.str(cooldown, "started_at"))

        private fun objects(json: JsonObject, field: String): List<JsonObject> = Json.array(json, field).map { it.asJsonObject }
    }
}
