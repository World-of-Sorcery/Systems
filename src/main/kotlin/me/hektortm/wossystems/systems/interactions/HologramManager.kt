package me.hektortm.wossystems.systems.interactions

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes
import com.github.retrooper.packetevents.util.Quaternion4f
import com.github.retrooper.packetevents.util.Vector3d
import com.github.retrooper.packetevents.util.Vector3f
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.condition.ConditionHandler
import me.hektortm.wossystems.condition.ConditionType
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.model.Interaction
import me.hektortm.wossystems.systems.interactions.model.InteractionHologram
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerRespawnEvent
import java.util.Optional
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class HologramManager(private val hub: DAOHub) : Listener {

    // ── Metadata index constants for Display / TextDisplay entities (MC 1.21.x) ──
    private enum class Meta(val index: Int) {
        // Display base
        INTERPOLATION_DELAY(8),
        INTERPOLATION_DURATION(9),
        TELEPORT_DURATION(10),
        TRANSLATION(11),
        SCALE(12),
        LEFT_ROTATION(13),
        RIGHT_ROTATION(14),
        BILLBOARD(15),
        BRIGHTNESS(16),
        VIEW_RANGE(17),
        SHADOW_RADIUS(18),
        SHADOW_STRENGTH(19),
        WIDTH(20),
        HEIGHT(21),
        GLOW_COLOR(22),
        // TextDisplay specific
        TEXT(23),
        LINE_WIDTH(24),
        BACKGROUND(25),
        TEXT_OPACITY(26),
        STYLE_FLAGS(27),
    }

    /** Controls which axis the TextDisplay rotates around to face the player. */
    enum class Billboard(private val value: Byte) {
        /** No rotation — fixed in world space. */
        FIXED(0),
        /** Rotates around the vertical (Y) axis only. */
        VERTICAL(1),
        /** Rotates around the horizontal axis only. */
        HORIZONTAL(2),
        /** Always faces the player (full billboard). */
        CENTER(3);

        fun value(): Byte = value
    }

    /** Horizontal text alignment for a TextDisplay. */
    enum class TextAlignment(private val value: Byte) {
        CENTER(0),
        LEFT(1),
        RIGHT(2);

        /** Returns the alignment encoded into bits 3–4 of the style flags byte. */
        fun styleFlags(): Byte = (value.toInt() shl 3).toByte()
    }

    private val conditionHandler: ConditionHandler = WoSSystems.getInstance().conditionHandler

    /**
     * Tracks the current state of holograms shown to a player for a given hologram key.
     * structFingerprint  — which hologram IDs are visible; change triggers full destroy+respawn
     * contentFingerprint — resolved text of all visible lines; change triggers metadata-only update (no flicker)
     * entityIds          — the packet entity IDs currently spawned
     */
    private data class HologramState(val structFingerprint: String, val contentFingerprint: String, val entityIds: List<Int>)

    // player UUID -> (hologramKey -> state)
    private val activeHolograms = HashMap<UUID, MutableMap<String, HologramState>>()

    /** player UUID -> the hologram keys the running pass has drawn (or kept away as out of range). */
    private val visited = HashMap<UUID, MutableSet<String>>()
    private val entityIdCounter = AtomicInteger(1_000_000)

    /** Starts a pass of the interaction task over every binding (see [endPass]). */
    fun beginPass() {
        visited.clear()
    }

    /**
     * Removes the holograms the pass no longer asked for: the interaction lost
     * its last hologram, was unbound or deleted, its NPC despawned, or the
     * player is in another world. Without this they stayed until a relog.
     */
    fun endPass() {
        for ((uuid, holograms) in activeHolograms) {
            val player = Bukkit.getPlayer(uuid)
            val keep: Set<String> = visited[uuid] ?: setOf()
            holograms.entries.removeIf { hologram ->
                if (keep.contains(hologram.key)) return@removeIf false
                if (player != null) destroyEntities(player, hologram.value.entityIds)
                true
            }
        }
    }

    /** Overload for block holograms — entity height is not applicable. */
    fun handleHolograms(player: Player, inter: Interaction, location: Location, npc: Boolean, key: InteractionKey?) {
        handleHolograms(player, inter, location, npc, key, 0.0)
    }

    /**
     * Called every interaction task tick for each player/location pair.
     * entityHeight — the bounding-box height of the NPC entity (ignored for blocks).
     */
    fun handleHolograms(player: Player, inter: Interaction, location: Location, npc: Boolean, key: InteractionKey?, entityHeight: Double) {
        val holograms = inter.holograms
        if (holograms.isEmpty()) return

        if (player.world != location.world) return

        val hologramKey = buildHologramKey(inter.interactionId, location)
        visited.computeIfAbsent(player.uniqueId) { HashSet() }.add(hologramKey)
        val inRange = player.location.distanceSquared(location) <= RENDER_DISTANCE_SQUARED

        if (inRange) {
            val visible = resolveVisibleHolograms(player, inter, holograms, key)
            val structFP = buildStructFingerprint(visible)
            val contentFP = buildContentFingerprint(player, visible, key)

            val current = getState(player, hologramKey)

            if (current == null) {
                spawnHolograms(player, visible, location, npc, entityHeight, hologramKey, structFP, contentFP, key)
            } else if (current.structFingerprint != structFP) {
                // Visible hologram set changed — full respawn needed (different settings/structure)
                destroyEntities(player, current.entityIds)
                removeState(player, hologramKey)
                spawnHolograms(player, visible, location, npc, entityHeight, hologramKey, structFP, contentFP, key)
            } else if (current.contentFingerprint != contentFP) {
                // The text or the settings changed (a cooldown counting down, an edit in the portal):
                // update the entity in place, no destroy/spawn means no flicker. Unchanged: nothing is sent.
                sendMetadataUpdate(player, current.entityIds[0], visible, key)
                setState(player, hologramKey, HologramState(structFP, contentFP, current.entityIds))
            }
        } else {
            val current = getState(player, hologramKey)
            if (current != null) {
                destroyEntities(player, current.entityIds)
                removeState(player, hologramKey)
            }
        }
    }

    /**
     * Evaluates conditions for each hologram and returns the list that should currently be displayed.
     * Respects behaviour (break/continue) in the same order as other interaction systems.
     */
    private fun resolveVisibleHolograms(player: Player, inter: Interaction, holograms: List<InteractionHologram>, key: InteractionKey?): List<InteractionHologram> {
        val result = ArrayList<InteractionHologram>()

        for (hologram in holograms) {
            val conditionList = hub.conditionDAO.getConditions(ConditionType.HOLOGRAM, inter.interactionId + ":" + hologram.hologramID)

            if (conditionList.isNotEmpty()) {
                val passes = if ("one".equals(hologram.matchType, ignoreCase = true)) {
                    conditionList.any { conditionHandler.evaluate(player, it, key) }
                } else {
                    conditionHandler.checkConditions(player, conditionList, key)
                }
                // Conditions failed — always skip to the next hologram regardless of behaviour.
                // behaviour only controls what happens AFTER a hologram is shown (matching particles/actions).
                if (!passes) continue
            }

            result.add(hologram)
            // The behaviour may be unset (NULL in the database): that is "continue".
            if ("break".equals(hologram.behaviour, ignoreCase = true)) break
        }

        return result
    }

    /** Which hologram IDs are currently visible. A change here means a full entity respawn is needed. */
    private fun buildStructFingerprint(holograms: List<InteractionHologram>): String {
        val sb = StringBuilder()
        for (h in holograms) sb.append(h.hologramID).append(';')
        return sb.toString()
    }

    /**
     * Resolved text of all visible lines per player, and their settings. A change here only needs a
     * metadata update, and it is the only thing that sends one.
     */
    private fun buildContentFingerprint(player: Player, holograms: List<InteractionHologram>, key: InteractionKey?): String {
        val sb = StringBuilder()
        for (h in holograms) {
            for (line in h.hologram) {
                sb.append(replacePlaceholders(line, player, key)).append('\n')
            }
            sb.append(h.settings).append('\u0000')
        }
        return sb.toString()
    }

    private fun spawnHolograms(
        player: Player,
        holograms: List<InteractionHologram>,
        location: Location,
        npc: Boolean,
        entityHeight: Double,
        hologramKey: String,
        structFP: String,
        contentFP: String,
        key: InteractionKey?,
    ) {
        if (holograms.isEmpty()) return

        // NPCs: the location is at the feet, so the whole height plus a gap puts the text above the head
        // (half the height, as it was, put it inside the body). Tune NPC_HEAD_OFFSET for fine adjustment.
        // Blocks: fixed offset from the block's Y, centered on the tile.
        val yBase = if (npc) location.y + entityHeight + NPC_HEAD_OFFSET else location.y + BLOCK_Y_OFFSET
        val x = if (npc) location.x else location.x + 0.5
        val z = if (npc) location.z else location.z + 0.5

        val combined = combinedText(player, holograms, key) ?: return

        val entityId = entityIdCounter.incrementAndGet()
        sendSpawnTextDisplay(player, entityId, x, yBase, z, combined, firstSettings(holograms))

        activeHolograms.computeIfAbsent(player.uniqueId) { HashMap() }[hologramKey] = HologramState(structFP, contentFP, listOf(entityId))
    }

    /** Every line of the visible holograms in one component, or null when they have no lines. */
    private fun combinedText(player: Player, holograms: List<InteractionHologram>, key: InteractionKey?): Component? {
        val lineComponents = ArrayList<Component>()
        for (hologram in holograms) {
            for (line in hologram.hologram) {
                lineComponents.add(buildLineComponent(line, player, key))
            }
        }
        if (lineComponents.isEmpty()) return null

        var combined = lineComponents[0]
        for (i in 1 until lineComponents.size) {
            combined = combined.append(Component.newline()).append(lineComponents[i])
        }
        return combined
    }

    /** The settings of the first hologram that has a non-blank settings JSON. */
    private fun firstSettings(holograms: List<InteractionHologram>): String? =
        holograms.map { it.settings }.firstOrNull { it != null && it.isNotBlank() }

    /**
     * The text with its {placeholder} tokens filled in for the player at this
     * binding (so local cooldowns show); unknown ones stay as written.
     */
    private fun replacePlaceholders(text: String?, player: Player, key: InteractionKey?): String? =
        WoSSystems.getInstance().placeholderResolver.resolvePlaceholders(text, player, key)

    private fun buildLineComponent(text: String?, player: Player, key: InteractionKey?): Component =
        ColorText.component(replacePlaceholders(text, player, key))

    /** Parses a settings JSON string into a JsonObject, or returns null if absent/invalid. */
    private fun parseSettings(settingsJson: String?): JsonObject? {
        if (settingsJson == null || settingsJson.isBlank()) return null
        return try {
            JsonParser.parseString(settingsJson).asJsonObject
        } catch (ignored: Exception) {
            null
        }
    }

    /**
     * Builds the full metadata list for a TextDisplay entity from a text component and optional settings.
     * Used by both the initial spawn and the live metadata update, so both paths stay in sync.
     */
    private fun buildDisplayMetadata(text: Component, settings: JsonObject?): List<EntityData<*>> {
        val metadata = ArrayList<EntityData<*>>()

        // Text component
        metadata.add(EntityData(Meta.TEXT.index, EntityDataTypes.ADV_COMPONENT, text))

        // Billboard — default: VERTICAL; overridden by settings
        var billboard = Billboard.VERTICAL.value()
        if (settings != null && settings.has("billboard")) {
            billboard = when (settings.get("billboard").asString) {
                "fixed" -> Billboard.FIXED.value()
                "horizontal" -> Billboard.HORIZONTAL.value()
                "center" -> Billboard.CENTER.value()
                else -> Billboard.VERTICAL.value()
            }
        }
        metadata.add(EntityData(Meta.BILLBOARD.index, EntityDataTypes.BYTE, billboard))

        if (settings != null) {
            // Style flags: shadow (bit 0), see_through (bit 1), default_background (bit 2), alignment (bits 3-4)
            var styleFlags = 0
            if (settings.has("shadow") && settings.get("shadow").asBoolean) styleFlags = styleFlags or 0x01
            if (settings.has("see_through") && settings.get("see_through").asBoolean) styleFlags = styleFlags or 0x02
            if (settings.has("default_background") && settings.get("default_background").asBoolean) styleFlags = styleFlags or 0x04
            if (settings.has("alignment")) {
                val alignBits = when (settings.get("alignment").asString) {
                    "left" -> 1
                    "right" -> 2
                    else -> 0 // center
                }
                styleFlags = styleFlags or (alignBits shl 3)
            }
            // Always sent, also 0: the live update after an edit in the portal reuses the entity, so
            // a flag turned off (see-through, shadow …) stayed on in game when nothing was sent.
            metadata.add(EntityData(Meta.STYLE_FLAGS.index, EntityDataTypes.BYTE, styleFlags.toByte()))

            if (settings.has("line_width")) {
                metadata.add(EntityData(Meta.LINE_WIDTH.index, EntityDataTypes.INT, settings.get("line_width").asInt))
            }
            if (settings.has("background")) {
                metadata.add(EntityData(Meta.BACKGROUND.index, EntityDataTypes.INT, settings.get("background").asInt))
            }
            if (settings.has("text_opacity")) {
                metadata.add(EntityData(Meta.TEXT_OPACITY.index, EntityDataTypes.BYTE, settings.get("text_opacity").asByte))
            }
            if (settings.has("shadow_radius")) {
                metadata.add(EntityData(Meta.SHADOW_RADIUS.index, EntityDataTypes.FLOAT, settings.get("shadow_radius").asFloat))
            }
            if (settings.has("shadow_strength")) {
                metadata.add(EntityData(Meta.SHADOW_STRENGTH.index, EntityDataTypes.FLOAT, settings.get("shadow_strength").asFloat))
            }
            if (settings.has("width")) {
                metadata.add(EntityData(Meta.WIDTH.index, EntityDataTypes.FLOAT, settings.get("width").asFloat))
            }
            if (settings.has("height")) {
                metadata.add(EntityData(Meta.HEIGHT.index, EntityDataTypes.FLOAT, settings.get("height").asFloat))
            }
            if (settings.has("glow_color_override")) {
                metadata.add(EntityData(Meta.GLOW_COLOR.index, EntityDataTypes.INT, settings.get("glow_color_override").asInt))
            }
            if (settings.has("view_range")) {
                metadata.add(EntityData(Meta.VIEW_RANGE.index, EntityDataTypes.FLOAT, settings.get("view_range").asFloat))
            }
            if (settings.has("interpolation_duration")) {
                metadata.add(EntityData(Meta.INTERPOLATION_DURATION.index, EntityDataTypes.INT, settings.get("interpolation_duration").asInt))
            }
            if (settings.has("start_interpolation")) {
                metadata.add(EntityData(Meta.INTERPOLATION_DELAY.index, EntityDataTypes.INT, settings.get("start_interpolation").asInt))
            }

            // Brightness override — skipped intentionally.
            // PacketEvents encodes OPTIONAL_INT as boolean+VarInt, but MC protocol expects
            // the compact OptVarInt format (value+1). Sending it corrupts the packet stream
            // and causes the client to disconnect with a network protocol error.

            if (settings.has("transformation")) {
                val transform = settings.getAsJsonObject("transformation")
                if (transform.has("translation")) {
                    val arr = transform.getAsJsonArray("translation")
                    metadata.add(EntityData(Meta.TRANSLATION.index, EntityDataTypes.VECTOR3F,
                        Vector3f(arr.get(0).asFloat, arr.get(1).asFloat, arr.get(2).asFloat)))
                }
                if (transform.has("scale")) {
                    val arr = transform.getAsJsonArray("scale")
                    metadata.add(EntityData(Meta.SCALE.index, EntityDataTypes.VECTOR3F,
                        Vector3f(arr.get(0).asFloat, arr.get(1).asFloat, arr.get(2).asFloat)))
                }
                if (transform.has("left_rotation")) {
                    val arr = transform.getAsJsonArray("left_rotation")
                    metadata.add(EntityData(Meta.LEFT_ROTATION.index, EntityDataTypes.QUATERNION,
                        Quaternion4f(arr.get(0).asFloat, arr.get(1).asFloat, arr.get(2).asFloat, arr.get(3).asFloat)))
                }
                if (transform.has("right_rotation")) {
                    val arr = transform.getAsJsonArray("right_rotation")
                    metadata.add(EntityData(Meta.RIGHT_ROTATION.index, EntityDataTypes.QUATERNION,
                        Quaternion4f(arr.get(0).asFloat, arr.get(1).asFloat, arr.get(2).asFloat, arr.get(3).asFloat)))
                }
            }
        }

        return metadata
    }

    private fun sendSpawnTextDisplay(player: Player, entityId: Int, x: Double, y: Double, z: Double, component: Component, settingsJson: String?) {
        val api = PacketEvents.getAPI() ?: return
        val user = api.playerManager.getUser(player) ?: return

        try {
            user.sendPacket(WrapperPlayServerSpawnEntity(
                entityId, Optional.of(UUID.randomUUID()), EntityTypes.TEXT_DISPLAY,
                Vector3d(x, y, z), 0f, 0f, 0f, 0, Optional.empty(),
            ))
            val metadata = buildDisplayMetadata(component, parseSettings(settingsJson))
            user.sendPacket(WrapperPlayServerEntityMetadata(entityId) { metadata })
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Sends a full metadata update (text + all settings) to an existing TextDisplay entity.
     * The entity is not removed or re-spawned, so there is no flicker.
     */
    private fun sendMetadataUpdate(player: Player, entityId: Int, holograms: List<InteractionHologram>, key: InteractionKey?) {
        val combined = combinedText(player, holograms, key) ?: return
        val settingsJson = firstSettings(holograms)

        val api = PacketEvents.getAPI() ?: return
        val user = api.playerManager.getUser(player) ?: return

        try {
            val metadata = buildDisplayMetadata(combined, parseSettings(settingsJson))
            user.sendPacket(WrapperPlayServerEntityMetadata(entityId) { metadata })
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun setState(player: Player, hologramKey: String, state: HologramState) {
        activeHolograms.computeIfAbsent(player.uniqueId) { HashMap() }[hologramKey] = state
    }

    // The client forgets every entity when it respawns or changes world; forget
    // them here too, so the next pass draws them again.
    @EventHandler
    fun onRespawn(event: PlayerRespawnEvent) {
        removeAllHolograms(event.player)
    }

    @EventHandler
    fun onWorldChange(event: PlayerChangedWorldEvent) {
        removeAllHolograms(event.player)
    }

    /** Remove ALL holograms for a player (e.g. on disconnect or plugin disable). */
    fun removeAllHolograms(player: Player) {
        val playerMap = activeHolograms.remove(player.uniqueId) ?: return
        destroyEntities(player, playerMap.values.flatMap { it.entityIds })
    }

    private fun destroyEntities(player: Player, ids: List<Int>) {
        if (ids.isEmpty()) return

        val api = PacketEvents.getAPI() ?: return
        val user = api.playerManager.getUser(player) ?: return

        user.sendPacket(WrapperPlayServerDestroyEntities(*ids.toIntArray()))
    }

    private fun getState(player: Player, hologramKey: String): HologramState? = activeHolograms[player.uniqueId]?.get(hologramKey)

    private fun removeState(player: Player, hologramKey: String) {
        activeHolograms[player.uniqueId]?.remove(hologramKey)
    }

    private fun buildHologramKey(interactionId: String?, location: Location): String =
        interactionId + ":" + location.world.name + ":" + location.blockX + ":" + location.blockY + ":" + location.blockZ

    private companion object {
        const val RENDER_DISTANCE_SQUARED = 16.0 * 16.0
        const val BLOCK_Y_OFFSET = 1.5

        /** Gap above the top of the NPC's bounding box (its head). */
        const val NPC_HEAD_OFFSET = 0.3
    }
}
