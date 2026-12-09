package me.hektortm.wossystems.systems.interactions

import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes
import com.github.retrooper.packetevents.util.Vector3d
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.condition.ConditionHandler
import me.hektortm.wossystems.condition.ConditionType
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.model.Interaction
import me.hektortm.wossystems.systems.interactions.model.InteractionHologram
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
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

/**
 * The holograms of interactions: one packet-only text display per player and binding, with
 * the lines of the holograms whose conditions pass. This class decides what each player sees
 * and keeps track of it; the text and the entity metadata come from [HologramLines].
 */
class HologramManager(private val hub: DAOHub) : Listener {

    private val conditionHandler: ConditionHandler = WoSSystems.getInstance().conditionHandler
    private val lines = HologramLines { line, player, key ->
        WoSSystems.getInstance().placeholderResolver.resolvePlaceholders(line, player, key)
    }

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
        lines.beginPass()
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

        val current = getState(player, hologramKey)
        if (!inRange) {
            if (current != null) {
                destroyEntities(player, current.entityIds)
                removeState(player, hologramKey)
            }
            return
        }

        val visible = resolveVisibleHolograms(player, inter, holograms, key)
        val structFP = hologramStructFingerprint(visible.map { it.hologramID }, npc, entityHeight)
        val contentFP = lines.contentFingerprint(player, visible, key)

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
    }

    /**
     * Evaluates conditions for each hologram and returns the list that should currently be displayed.
     * Respects behaviour (break/continue) in the same order as other interaction systems.
     */
    private fun resolveVisibleHolograms(player: Player, inter: Interaction, holograms: List<InteractionHologram>, bindingKey: InteractionKey?): List<InteractionHologram> {
        val key = bindingKey?.forInteraction(inter.interactionId)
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

        val combined = lines.combined(player, holograms, key) ?: return
        val entityId = entityIdCounter.incrementAndGet()
        val user = Packets.user(player)
        if (user != null) {
            try {
                user.sendPacket(WrapperPlayServerSpawnEntity(
                    entityId, Optional.of(UUID.randomUUID()), EntityTypes.TEXT_DISPLAY,
                    Vector3d(x, yBase, z), 0f, 0f, 0f, 0, Optional.empty(),
                ))
                val metadata = lines.metadata(combined, holograms)
                user.sendPacket(WrapperPlayServerEntityMetadata(entityId) { metadata })
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        activeHolograms.computeIfAbsent(player.uniqueId) { HashMap() }[hologramKey] = HologramState(structFP, contentFP, listOf(entityId))
    }

    /**
     * Sends a full metadata update (text + all settings) to an existing TextDisplay entity.
     * The entity is not removed or re-spawned, so there is no flicker.
     */
    private fun sendMetadataUpdate(player: Player, entityId: Int, holograms: List<InteractionHologram>, key: InteractionKey?) {
        val combined = lines.combined(player, holograms, key) ?: return
        val user = Packets.user(player) ?: return
        try {
            val metadata = lines.metadata(combined, holograms)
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
        val user = Packets.user(player) ?: return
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

/**
 * What decides that a shown hologram set must be spawned again: the visible holograms and, at an
 * NPC, its height for the player (an NPC look can change it; the holograms sit on top). Rounded to
 * a centimetre so a float wobble does not respawn them.
 */
internal fun hologramStructFingerprint(ids: List<Int>, npc: Boolean, height: Double): String {
    val sb = StringBuilder()
    for (id in ids) sb.append(id).append(';')
    if (npc) sb.append("h").append(Math.round(height * 100))
    return sb.toString()
}
