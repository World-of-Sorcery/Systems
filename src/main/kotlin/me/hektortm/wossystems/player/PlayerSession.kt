package me.hektortm.wossystems.player

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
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
    @JvmRecord
    data class OwnedCosmetic(val id: String?, val type: CosmeticType, val obtainedAt: String?)

    @JvmField val balances: MutableMap<String, Long> = ConcurrentHashMap()
    @JvmField val stats: MutableMap<String, Long> = ConcurrentHashMap()
    @JvmField val permanentUnlocks: MutableSet<String> = ConcurrentHashMap.newKeySet()
    @JvmField val tempUnlocks: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Owned cosmetics keyed by [cosmeticKey]. */
    @JvmField val cosmetics: MutableMap<String, OwnedCosmetic> = ConcurrentHashMap()
    @JvmField val equippedCosmetics: MutableMap<CosmeticType, String> = ConcurrentHashMap()

    /** Global cooldown id → start. */
    @JvmField val cooldowns: MutableMap<String, Instant> = ConcurrentHashMap()

    /** [localCooldownKey] → start. */
    @JvmField val localCooldowns: MutableMap<String, Instant> = ConcurrentHashMap()

    /** Running timer id → start (saved, dropped once older than the timer's max duration). */
    @JvmField val timers: MutableMap<String, Instant> = ConcurrentHashMap()

    /** Timer id → the player's best time in ms in this realm. */
    @JvmField val timerBests: MutableMap<String, Long> = ConcurrentHashMap()

    /** Timer id → the time in ms of the run that stopped last (`{timers.last:<id>}`); not saved. */
    @JvmField val lastRuns: MutableMap<String, Long> = ConcurrentHashMap()

    /** Quest id → the quest engine's saved state document. */
    @JvmField val quests: MutableMap<String, JsonObject> = ConcurrentHashMap()
    @JvmField val completedQuests: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Profile showcase: slot index → citem id. */
    @JvmField val showcase: MutableMap<Int, String> = ConcurrentHashMap()

    /** The session's magic (null: none written yet in this realm) and known spells (magic spec §4); read by MagicPlayers at load. */
    @JvmField var magic: JsonObject? = null
    @JvmField val spells: MutableList<String> = CopyOnWriteArrayList()

    /** Level and XP per known spell ({id: {level, xp}}; null from an older API). */
    @JvmField var spellProgress: JsonObject? = null

    @Volatile
    private var nickname: String? = null

    @Volatile
    private var bio: String? = null

    fun uuid(): UUID = uuid

    fun username(): String? = username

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
        @JvmStatic
        fun cosmeticKey(type: CosmeticType, id: String?): String = type.name + ":" + id

        @JvmStatic
        fun localCooldownKey(cooldownId: String?, interactionKey: String?): String = cooldownId + "\u0000" + interactionKey

        /** Builds a session from the API's session document. */
        @JvmStatic
        fun fromJson(json: JsonObject): PlayerSession {
            val player = Json.`object`(json, "player")
            val s = PlayerSession(UUID.fromString(Json.str(player, "uuid")), Json.str(player, "username"))

            for (b in objects(json, "balances")) s.balances[Json.str(b, "currency")!!] = Json.lng(b, "amount", 0)
            for (st in objects(json, "stats")) s.stats[Json.str(st, "stat_id")!!] = Json.lng(st, "value", 0)
            for (u in objects(json, "unlockables")) {
                (if (Json.bool(u, "temp", false)) s.tempUnlocks else s.permanentUnlocks).add(Json.str(u, "unlockable_id")!!)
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
                s.cooldowns[Json.str(c, "cooldown_id")!!] = Instant.parse(Json.str(c, "started_at"))
            }
            for (t in objects(json, "timers")) {
                s.timers[Json.str(t, "timer_id")!!] = Instant.parse(Json.str(t, "started_at"))
            }
            for (t in objects(json, "timer_bests")) s.timerBests[Json.str(t, "timer_id")!!] = Json.lng(t, "best_ms", 0)
            for (c in objects(json, "local_cooldowns")) {
                s.localCooldowns[localCooldownKey(Json.str(c, "cooldown_id"), Json.str(c, "interaction_key"))] =
                    Instant.parse(Json.str(c, "started_at"))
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
            return s
        }

        private fun objects(json: JsonObject, field: String): List<JsonObject> = Json.array(json, field).map { it.asJsonObject }
    }
}
