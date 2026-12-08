package me.hektortm.wossystems.systems.cosmetic

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.player.ApiWriter.Companion.seg
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSession.OwnedCosmetic
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.cosmetic.model.Cosmetic
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import me.hektortm.wossystems.systems.quests.QuestHooks
import org.bukkit.entity.Player
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Cosmetics (titles, badges): definitions from `/v1/content/cosmetics`; what each
 * player owns and has equipped lives in their [PlayerSession]. One cosmetic of each
 * type can be equipped.
 */
class CosmeticsDAO(s: ApiServices) {
    private val sessions: PlayerSessions = s.sessions
    private val writer: ApiWriter = s.writer
    private val definitions: ContentStore<Cosmetic> = s.content.register(
        ContentStore(
            "cosmetics", "Cosmetic",
            ApiSource.flat(
                s.api, "/v1/content/cosmetics", "id",
                { j ->
                    Cosmetic(
                        Json.str(j, "id"), Json.str(j, "type"), Json.str(j, "display"),
                        Json.str(j, "description"), Json.str(j, "permission"),
                    )
                },
                s.log,
            ),
        ),
    )

    // ─── Ownership / equip ──────────────────────────────────────────────────────

    /** Grants the cosmetic (unequipped), stamped with today's date. */
    fun giveCosmetic(type: CosmeticType, id: String, uuid: UUID) {
        val obtainedAt = OBTAINED.format(LocalDate.now())
        val s = sessions.getOrFetch(uuid)
        if (s != null && s.cosmetics.putIfAbsent(PlayerSession.cosmeticKey(type, id), OwnedCosmetic(id, type, obtainedAt)) == null) {
            QuestHooks.report(uuid, "cosmetic", "obtained", mapOf("cosmetic" to id))
        }
        writer.put(path(uuid, type, id), body("obtained_at", obtainedAt))
    }

    fun takeCosmetic(type: CosmeticType, id: String, uuid: UUID) {
        val s = sessions.getOrFetch(uuid)
        if (s != null) {
            s.cosmetics.remove(PlayerSession.cosmeticKey(type, id))
            s.equippedCosmetics.remove(type, id)
        }
        writer.delete(path(uuid, type, id))
    }

    /** Grants (if needed) and equips the cosmetic. */
    fun setCosmetic(type: CosmeticType, id: String, uuid: UUID) {
        val obtainedAt = OBTAINED.format(LocalDate.now())
        val s = sessions.getOrFetch(uuid)
        if (s != null) {
            if (s.cosmetics.putIfAbsent(PlayerSession.cosmeticKey(type, id), OwnedCosmetic(id, type, obtainedAt)) == null) {
                QuestHooks.report(uuid, "cosmetic", "obtained", mapOf("cosmetic" to id))
            }
            s.equippedCosmetics[type] = id
        }
        writer.put(path(uuid, type, id) + "/equip", body("obtained_at", obtainedAt))
        QuestHooks.report(uuid, "cosmetic", "equipped", mapOf("cosmetic" to id))
    }

    /** Equips an owned cosmetic, unequipping the previous one of that type. */
    fun equipCosmetic(p: Player, type: CosmeticType, id: String) {
        setCosmetic(type, id, p.uniqueId)
    }

    /** Unequips whatever cosmetic of `type` is equipped (the player keeps it). No-op if none is. */
    fun unequipCosmetic(p: Player, type: CosmeticType) {
        val id = getCurrentCosmeticId(p, type) ?: return
        sessions.get(p.uniqueId)?.equippedCosmetics?.remove(type, id)
        writer.delete(path(p.uniqueId, type, id) + "/equip")
    }

    fun hasCosmetic(uuid: UUID, type: CosmeticType, id: String?): Boolean =
        sessions.getOrFetch(uuid)?.cosmetics?.containsKey(PlayerSession.cosmeticKey(type, id)) == true

    /** Ids of every cosmetic of `type` the player owns. */
    fun getPlayerCosmetics(p: Player, type: CosmeticType): List<String> {
        val s = sessions.getOrFetch(p.uniqueId) ?: return listOf()
        return s.cosmetics.values.filter { it.type == type }.mapNotNull { it.id }
    }

    /** When the player obtained the cosmetic (e.g. "Mon, Jan 01 2024"), or `null`. */
    fun getPlayerObtainedTime(p: Player, id: String): String? {
        val s = sessions.getOrFetch(p.uniqueId) ?: return null
        return s.cosmetics.values.firstOrNull { it.id == id }?.obtainedAt
    }

    /** The id of the equipped cosmetic of `type`, or `null`. */
    fun getCurrentCosmeticId(p: Player, type: CosmeticType): String? = sessions.getOrFetch(p.uniqueId)?.equippedCosmetics?.get(type)

    /** The display text of the equipped cosmetic of `type`, or `null`. */
    fun getCurrentCosmetic(p: Player, type: CosmeticType): String? {
        val id = getCurrentCosmeticId(p, type) ?: return null
        return getCosmeticDisplay(type, id)
    }

    // ─── Definitions ────────────────────────────────────────────────────────────

    /** `id → permission` for every cosmetic of `type` that is granted by a permission. */
    fun getPermissionCosmetics(type: CosmeticType): Map<String?, String> {
        val out = HashMap<String?, String>()
        for (c in definitions.all()) {
            val permission = c.permission
            if (permission != null && type.name.equals(c.type, ignoreCase = true)) out[c.id] = permission
        }
        return out
    }

    fun cosmeticExists(type: CosmeticType, id: String?): Boolean {
        val def = definitions.get(id)
        return def != null && type.name.equals(def.type, ignoreCase = true)
    }

    @Suppress("UNUSED_PARAMETER") // type: kept for the callers, ids are unique across types
    fun getCosmeticDescription(type: CosmeticType, id: String?): String? {
        val description = definitions.get(id)?.description ?: return "§7Default"
        return withPlaceholders(description)
    }

    @Suppress("UNUSED_PARAMETER") // type: kept for the callers, ids are unique across types
    fun getCosmeticDisplay(type: CosmeticType, id: String?): String? = withPlaceholders(definitions.get(id)?.display)

    private companion object {
        val OBTAINED: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM dd yyyy", Locale.ENGLISH)

        /**
         * Fills in the placeholders that need no player (`{glyph:id}`, `{shift:n}`, constants), so
         * glyphs show in chat, the tab list, profiles and the cosmetic menu alike.
         */
        fun withPlaceholders(text: String?): String? =
            if (text == null) null else WoSSystems.getInstance().placeholderResolver.resolvePlaceholders(text, null)

        fun path(uuid: UUID, type: CosmeticType, id: String): String = "/v1/players/" + uuid + "/cosmetics/" + type.name + "/" + seg(id)
    }
}
