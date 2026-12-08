package me.hektortm.wossystems.systems.debug

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes
import com.github.retrooper.packetevents.util.Vector3d
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerRespawnEvent
import java.util.Optional
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * The labels debug mode shows above every block and NPC an interaction is
 * bound to: the interaction's id and the binding. Packets only, like the
 * holograms, and only for players with debug mode on. Drawn by the interaction
 * task's pass: a label that pass no longer asks for (out of range, unbound,
 * debug mode switched off) is removed at its end.
 */
class DebugLabels(private val debug: DebugMode) : Listener {

    private data class Label(val entityId: Int, val at: Location)

    private val entityIdCounter = AtomicInteger(FIRST_ENTITY_ID)

    /** player → (interaction and binding → the label they see). */
    private val shown = HashMap<UUID, MutableMap<String, Label>>()

    /** player → the labels this pass asked for. */
    private val wanted = HashMap<UUID, MutableSet<String>>()

    fun beginPass() {
        wanted.clear()
    }

    /**
     * Shows the label of one binding to the player, if they have debug mode on
     * and are near it.
     *
     * @param location     the bound block, or the NPC's feet
     * @param entityHeight the NPC's height (ignored for blocks)
     */
    fun show(player: Player, interactionId: String, key: InteractionKey, location: Location, npc: Boolean, entityHeight: Double) {
        if (!debug.isOn(player) || player.world != location.world) return
        if (player.location.distanceSquared(location) > RANGE_SQUARED) return

        val id = interactionId + "@" + key.key
        wanted.getOrPut(player.uniqueId) { HashSet() }.add(id)
        val at = if (npc) {
            location.clone().add(0.0, entityHeight * 0.5 + NPC_Y_OFFSET, 0.0)
        } else {
            location.clone().add(0.5, BLOCK_Y_OFFSET, 0.5)
        }

        val labels = shown.getOrPut(player.uniqueId) { HashMap() }
        val current = labels[id]
        if (current != null && current.at.distanceSquared(at) <= MOVED_SQUARED) return
        if (current != null) destroy(player, current.entityId)

        val entityId = entityIdCounter.incrementAndGet()
        spawn(player, entityId, at, DebugFormat.label(interactionId, key.key))
        labels[id] = Label(entityId, at)
    }

    /** Removes every label the pass didn't ask for. */
    fun endPass() {
        val players = shown.entries.iterator()
        while (players.hasNext()) {
            val entry = players.next()
            val player = Bukkit.getPlayer(entry.key)
            val keep: Set<String> = wanted[entry.key] ?: setOf()
            entry.value.entries.removeIf { label ->
                if (keep.contains(label.key)) return@removeIf false
                if (player != null) destroy(player, label.value.entityId)
                true
            }
            if (entry.value.isEmpty()) players.remove()
        }
    }

    /** The client dropped its entities: the next pass shows the labels again. */
    @EventHandler
    fun onWorldChange(event: PlayerChangedWorldEvent) {
        shown.remove(event.player.uniqueId)
    }

    @EventHandler
    fun onRespawn(event: PlayerRespawnEvent) {
        shown.remove(event.player.uniqueId)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        shown.remove(event.player.uniqueId)
    }

    private fun spawn(player: Player, entityId: Int, at: Location, text: String) {
        val user = PacketEvents.getAPI()?.playerManager?.getUser(player) ?: return

        user.sendPacket(
            WrapperPlayServerSpawnEntity(
                entityId, Optional.of(UUID.randomUUID()), EntityTypes.TEXT_DISPLAY,
                Vector3d(at.x, at.y, at.z), 0f, 0f, 0f, 0, Optional.empty(),
            ),
        )
        val metadata: List<EntityData<*>> = listOf(
            EntityData(META_TEXT, EntityDataTypes.ADV_COMPONENT, LegacyComponentSerializer.legacySection().deserialize(text)),
            EntityData(META_BILLBOARD, EntityDataTypes.BYTE, BILLBOARD_CENTER),
            EntityData(META_STYLE_FLAGS, EntityDataTypes.BYTE, STYLE_SEE_THROUGH),
        )
        user.sendPacket(WrapperPlayServerEntityMetadata(entityId) { metadata })
    }

    private fun destroy(player: Player, entityId: Int) {
        PacketEvents.getAPI()?.playerManager?.getUser(player)?.sendPacket(WrapperPlayServerDestroyEntities(entityId))
    }

    private companion object {
        const val RANGE_SQUARED = 16.0 * 16.0

        /** Above where the interaction's own hologram starts (1.5 over a block). */
        const val BLOCK_Y_OFFSET = 2.3
        const val NPC_Y_OFFSET = 0.8

        /** An NPC that moved further than this gets its label again at the new place. */
        const val MOVED_SQUARED = 0.2 * 0.2

        // Metadata indexes of a text display (MC 1.21.x), as in HologramManager.
        const val META_BILLBOARD = 15
        const val META_TEXT = 23
        const val META_STYLE_FLAGS = 27
        const val BILLBOARD_CENTER: Byte = 3
        const val STYLE_SEE_THROUGH: Byte = 0x02

        /** Apart from the holograms' and the displays' ids. */
        const val FIRST_ENTITY_ID = 3_000_000
    }
}
