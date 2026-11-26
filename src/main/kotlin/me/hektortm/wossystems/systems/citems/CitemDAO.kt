package me.hektortm.wossystems.systems.citems

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.util.Parsers
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.logging.Level

/**
 * Custom items: the definitions come from wos-api (`/v1/content/citems`),
 * built into [ItemStack]s once and cached. Items placed in the world as
 * displays (`/v1/server/placed-citems`) are loaded at startup, kept in
 * memory keyed by block location, and written through on every change.
 */
class CitemDAO(s: ApiServices) {
    /** An item placed in the world as a display entity. */
    @JvmRecord
    data class Placed(val blockLocation: String, val citemId: String, val owner: UUID, val displayLocation: String, val creative: Boolean)

    /** A placed item a pull-back took away: its display and block are still in this server's world. */
    @JvmRecord
    data class Removal(val blockLocation: String, val citemId: String, val displayLocation: String)

    /** A placed item whose custom item has a placed interaction: where it stands and which interaction. */
    @JvmRecord
    data class PlacedAction(val block: Location, val interactionId: String)

    private val plugin: WoSSystems = WoSSystems.getPlugin(WoSSystems::class.java)
    private val logName = "CitemDAO"
    private val writer: ApiWriter = s.writer
    private val api: WosApi = s.api
    private val store: ContentStore<ItemStack> = s.content.register(ContentStore("citems", "Citem",
        ApiSource.flat(s.api, "/v1/content/citems", "id",
            { j -> CitemBuilder.build(Json.str(j, "id"), Json.str(j, "data", "{}")) }, s.log)))
    private val placed: ContentStore<Placed> = s.content.register(ContentStore("placed-citems", "Placed item",
        ApiSource.flat(s.api, "/v1/server/placed-citems", "block_location", { j ->
            Placed(
                Json.str(j, "block_location")!!, Json.str(j, "citem_id")!!, UUID.fromString(Json.str(j, "owner_uuid")),
                Json.str(j, "display_location")!!, Json.bool(j, "creative_placed", false),
            )
        }, s.log)))

    /** The placed items with a placed interaction; rebuilt after either store changed. */
    @Volatile
    private var placedActions: List<PlacedAction> = listOf()

    @Volatile
    private var placedActionsDirty = true

    init {
        store.onChange { placedActionsDirty = true }
        placed.onChange { placedActionsDirty = true }
    }

    /**
     * The placed items whose custom item has a placed interaction, for the
     * interaction task to draw that interaction's particles, holograms and
     * displays at. Built from the stores only after one of them changed, so a
     * pass costs no item lookups. An item in a world that isn't loaded is left
     * out and looked for again in the next pass. Main thread.
     */
    fun placedActions(): List<PlacedAction> {
        if (!placedActionsDirty) return placedActions
        placedActionsDirty = false // before reading: a change while building marks it again
        val actionOf = HashMap<String, String>()
        val result = ArrayList<PlacedAction>()
        for (p in placed.all()) {
            val interactionId = actionOf.computeIfAbsent(p.citemId) { placedActionOf(it) }
            if (interactionId.isEmpty()) continue
            val world = p.blockLocation.split(",", limit = 2)[0]
            if (Bukkit.getWorld(world) == null) {
                placedActionsDirty = true
                continue
            }
            val block = Parsers.stringToLocation(p.blockLocation)
            if (block != null) result.add(PlacedAction(block, interactionId))
        }
        placedActions = result.toList()
        return placedActions
    }

    /** The item's placed interaction, or "" when it has none (or the item is unknown). */
    private fun placedActionOf(citemId: String): String {
        val item = store.get(citemId)
        if (item == null || !item.hasItemMeta()) return ""
        return item.itemMeta.persistentDataContainer.get(Keys.PLACED_ACTION.get(), PersistentDataType.STRING) ?: ""
    }

    /** Reloads every item definition from the API (the `/citems reload` command). Blocking. */
    fun preloadAll() {
        try {
            store.preload()
            plugin.logger.info(logName + ": reloaded " + store.size() + " item(s).")
        } catch (e: ApiException) {
            WoSSystems.discordLog(Level.SEVERE, "CID:preload", "Failed to reload items from the API: ", e)
        }
    }

    /** Runs `listener` after every load and reload of the item definitions (on the thread that loaded). */
    fun onChange(listener: Runnable) {
        store.onChange { listener.run() }
    }

    /** A clone of the cached item, or `null` if it doesn't exist. */
    fun getCitem(id: String?): ItemStack? = store.get(id)?.clone()

    fun citemExists(id: String?): Boolean = store.exists(id)

    /** The id of the citem marked as the wand (magic spec §6.2; wos-api allows one), or null. */
    fun wandId(): String? {
        for ((key, item) in store.asMap()) {
            if (item.hasItemMeta() &&
                item.itemMeta.persistentDataContainer.has(Keys.WAND.get(), PersistentDataType.BOOLEAN)
            ) {
                return key
            }
        }
        return null
    }

    // ─── Placed item displays ───────────────────────────────────────────────────

    /** Records an item placed as a display at `blockLocation`. */
    fun createItemDisplay(id: String, ownerUUID: UUID, blockLocation: Location, displayLocation: Location, isCreative: Boolean) {
        save(Placed(Parsers.locationToString(blockLocation), id, ownerUUID,
            Parsers.locationToString(displayLocation), isCreative))
    }

    /** Removes the placed item at `location` if `ownerUUID` placed it. */
    fun removeItemDisplay(ownerUUID: UUID?, location: Location) {
        val p = at(location)
        if (p == null || p.owner != ownerUUID) return
        placed.remove(p.blockLocation)
        writer.delete("/v1/server/placed-citems?block_location=" + URLEncoder.encode(p.blockLocation, StandardCharsets.UTF_8))
    }

    /** Who placed the item at `location`, or `null`. */
    fun getUUID(location: Location): UUID? = at(location)?.owner

    fun isCreativePlaced(location: Location): Boolean = at(location)?.creative == true

    /** The display entity location of the item placed at `location`, or `null`. */
    fun getDisplayLocation(location: Location): Location? {
        val p = at(location) ?: return null
        return Parsers.stringToLocation(p.displayLocation)
    }

    /** The citem id of the item placed at `location`, or `null`. */
    fun getItemDisplayID(location: Location): String? = at(location)?.citemId

    /** The "placed" interaction of the item placed at `location`; null when there is none. */
    fun placedActionAt(location: Location): String? {
        val p = at(location) ?: return null
        val id = placedActionOf(p.citemId)
        return id.ifEmpty { null }
    }

    fun isItemDisplay(location: Location): Boolean = at(location) != null

    fun isItemDisplayOwner(location: Location, uuid: UUID?): Boolean {
        val p = at(location)
        return p != null && p.owner == uuid
    }

    // ─── Placed items a pull-back took away ─────────────────────────────────────

    /**
     * The placed items a pull-back took away from this server's world set
     * (`GET /v1/server/placed-citems/removals`); their rows are gone, the
     * display entities and blocks are not. Blocking.
     */
    @Throws(ApiException::class)
    fun placedRemovals(): List<Removal> {
        val out = ArrayList<Removal>()
        for (el in api.getJson("/v1/server/placed-citems/removals").asJsonArray) {
            val j = el.asJsonObject
            out.add(Removal(Json.str(j, "block_location")!!, Json.str(j, "citem_id")!!, Json.str(j, "display_location")!!))
        }
        return out
    }

    /** The removal at `blockLocation` is done (or no longer wanted): its entry goes. */
    fun placedRemovalDone(blockLocation: String) {
        writer.delete("/v1/server/placed-citems/removals?block_location=" + URLEncoder.encode(blockLocation, StandardCharsets.UTF_8))
    }

    private fun at(location: Location): Placed? = placed.get(Parsers.locationToString(location))

    private fun save(p: Placed) {
        placed.put(p.blockLocation, p)
        writer.put("/v1/server/placed-citems", body(
            "block_location", p.blockLocation, "citem_id", p.citemId, "owner_uuid", p.owner.toString(),
            "display_location", p.displayLocation, "creative_placed", p.creative))
    }
}
