package me.hektortm.wossystems.systems.interactions

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.condition.ConditionDAO
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.systems.interactions.model.Interaction
import me.hektortm.wossystems.systems.interactions.model.InteractionAction
import me.hektortm.wossystems.systems.interactions.model.InteractionDisplay
import me.hektortm.wossystems.systems.interactions.model.InteractionHologram
import me.hektortm.wossystems.systems.interactions.model.InteractionNpcLook
import me.hektortm.wossystems.systems.interactions.model.InteractionParticles
import me.hektortm.wossystems.util.Parsers
import org.bukkit.Location
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

/**
 * Interactions: the definition (actions, particles, holograms, displays and their
 * conditions) comes from wos-api (`/v1/content/interactions/{id}`); the
 * in-world bindings (NPCs and blocks an interaction is attached to) come from
 * `/v1/server/interaction-bindings`, are indexed in memory and written
 * through when changed in-game.
 */
class InteractionDAO(s: ApiServices, private val conditions: ConditionDAO) {
    private val writer: ApiWriter = s.writer

    /** Serialised block location → interaction id. */
    private val blockIndex: MutableMap<String, String> = ConcurrentHashMap()

    /** Citizens NPC id → interaction id. */
    private val npcIndex: MutableMap<Int, String> = ConcurrentHashMap()

    private val store: ContentStore<Interaction>

    init {
        // Registered before the interactions: map() reads the binding indexes.
        s.content.register(ContentStore("interaction-bindings", "Interaction bindings", bindingsSource(s.api)))
            .onChange { bindings ->
                val doc = bindings.get("all")
                if (doc != null) loadBindings(doc)
            }
        store = s.content.register(ContentStore("interactions", "Interaction",
            ApiSource.tree(s.api, "/v1/content/interactions", { map(it) }, s.log)))
    }

    // ── Bindings ───────────────────────────────────────────────────────────────

    /** Refills the binding indexes from a `GET /v1/server/interaction-bindings` document. */
    private fun loadBindings(doc: JsonObject) {
        npcIndex.clear()
        blockIndex.clear()
        for (el in Json.array(doc, "npcs")) {
            val b = el.asJsonObject
            npcIndex[Json.integer(b, "npc_id", 0)] = Json.str(b, "interaction_id")!!
        }
        for (el in Json.array(doc, "blocks")) {
            val b = el.asJsonObject
            blockIndex[Json.str(b, "location")!!] = Json.str(b, "interaction_id")!!
        }
    }

    /** Binds an NPC; `false` if the interaction is unknown or the NPC is already bound. */
    fun bindNPC(id: String, npcId: Int): Boolean {
        if (!store.exists(id) || npcIndex.putIfAbsent(npcId, id) != null) return false
        writer.put("/v1/server/interaction-bindings/npcs/$npcId", body("interaction_id", id))
        store.get(id)!!.npcIDs.add(npcId)
        return true
    }

    /** Binds a block; `false` if the interaction is unknown or the block is already bound. */
    fun bindBlock(id: String, loc: Location): Boolean {
        val block = Parsers.locationToString(loc)
        if (!store.exists(id) || blockIndex.putIfAbsent(block, id) != null) return false
        writer.put("/v1/server/interaction-bindings/blocks", body("interaction_id", id, "location", block))
        store.get(id)!!.blockLocations.add(loc)
        return true
    }

    fun unbindNpc(npcId: Int): Boolean {
        val interId = npcIndex.remove(npcId) ?: return false
        writer.delete("/v1/server/interaction-bindings/npcs/$npcId")
        store.get(interId)?.npcIDs?.remove(npcId)
        return true
    }

    fun unbindBlock(loc: Location): Boolean {
        val location = Parsers.locationToString(loc)
        val interId = blockIndex.remove(location) ?: return false
        writer.delete("/v1/server/interaction-bindings/blocks?location=" + URLEncoder.encode(location, StandardCharsets.UTF_8))
        store.get(interId)?.blockLocations?.removeIf { l -> Parsers.locationToString(l) == location }
        return true
    }

    // ── Lookups (memory only) ──────────────────────────────────────────────────

    fun getInteractionByID(id: String?): Interaction? = store.get(id)

    fun getBound(loc: Location): String? = blockIndex[Parsers.locationToString(loc)]

    fun getNpcBound(npcId: Int): String? = npcIndex[npcId]

    /** The blocks the interaction is bound to (the quest engine looks for a step's target). */
    fun blocksOf(interactionId: String): List<Location> =
        blockIndex.entries.filter { interactionId == it.value }.mapNotNull { Parsers.stringToLocation(it.key) }

    /** The Citizens NPCs the interaction is bound to. */
    fun npcsOf(interactionId: String): List<Int> = npcIndex.entries.filter { interactionId == it.value }.map { it.key }

    fun getAllBlockLocations(): List<Location?> = blockIndex.keys.map { Parsers.stringToLocation(it) }

    fun interactionExists(id: String?): Boolean = store.exists(id)

    fun cache(): List<Interaction> = ArrayList(store.all())

    // ── tree → model ───────────────────────────────────────────────────────────

    private fun map(tree: JsonObject): Interaction {
        val id = Json.str(tree, "id")
        val childConditions = JsonArray()

        val actions = ArrayList<InteractionAction>()
        for (el in Json.array(tree, "actions")) {
            val a = el.asJsonObject
            actions.add(InteractionAction(id, Json.str(a, "description"), Json.str(a, "behaviour"), Json.str(a, "matchtype"),
                Json.integer(a, "action_id", 0), Json.strings(a, "actions")))
            childConditions.addAll(Json.array(a, "conditions"))
        }

        val particles = ArrayList<InteractionParticles>()
        for (el in Json.array(tree, "particles")) {
            val p = el.asJsonObject
            particles.add(InteractionParticles(id, Json.str(p, "description"), Json.str(p, "behaviour"), Json.str(p, "matchtype"),
                Json.integer(p, "particle_id", 0), Json.str(p, "particle"), Json.str(p, "particle_color")))
            childConditions.addAll(Json.array(p, "conditions"))
        }

        val holograms = ArrayList<InteractionHologram>()
        for (el in Json.array(tree, "holograms")) {
            val h = el.asJsonObject
            holograms.add(InteractionHologram(id, Json.integer(h, "hologram_id", 0), Json.str(h, "description"), Json.str(h, "behaviour"),
                Json.str(h, "matchtype"), Json.strings(h, "hologram"), Json.str(h, "settings")))
            childConditions.addAll(Json.array(h, "conditions"))
        }

        val displays = ArrayList<InteractionDisplay>()
        for (el in Json.array(tree, "displays")) {
            val d = el.asJsonObject
            displays.add(InteractionDisplay(id, Json.integer(d, "display_id", 0), Json.str(d, "behaviour", "continue"),
                Json.str(d, "matchtype", "all"), Json.str(d, "settings")))
            childConditions.addAll(Json.array(d, "conditions"))
        }

        // A tree from an API without NPC looks has no "npc_looks": the list stays empty.
        val npcLooks = ArrayList<InteractionNpcLook>()
        for (el in Json.array(tree, "npc_looks")) {
            val n = el.asJsonObject
            npcLooks.add(InteractionNpcLook(id, Json.integer(n, "npc_look_id", 0), Json.str(n, "behaviour", "continue"),
                Json.str(n, "matchtype", "all"), Json.str(n, "settings")))
            childConditions.addAll(Json.array(n, "conditions"))
        }

        conditions.replaceChildren(CONDITION_TYPES, id!!, childConditions)

        // A block in a world this server doesn't have: kept out, so unbinding others can't trip on it.
        val blocks = blockIndex.entries.filter { id == it.value }.mapNotNullTo(ArrayList()) { Parsers.stringToLocation(it.key) }
        val npcs = npcIndex.entries.filter { id == it.value }.mapTo(ArrayList()) { it.key }

        return Interaction(id, actions, holograms, displays, particles, blocks, npcs, npcLooks)
    }

    private companion object {
        val CONDITION_TYPES: Set<String> = setOf("interaction", "particle", "hologram", "display", "npclook")

        /** All bindings as one document under the key `"all"`. */
        fun bindingsSource(api: WosApi): ContentStore.Source<JsonObject> = object : ContentStore.Source<JsonObject> {
            @Throws(ApiException::class)
            override fun loadAll(): Map<String, JsonObject> =
                mapOf("all" to api.getJson("/v1/server/interaction-bindings").asJsonObject)

            @Throws(ApiException::class)
            override fun loadOne(id: String): Optional<JsonObject> = Optional.of(loadAll()["all"]!!)
        }
    }
}
