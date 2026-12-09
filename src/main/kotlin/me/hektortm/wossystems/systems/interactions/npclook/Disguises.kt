package me.hektortm.wossystems.systems.interactions.npclook

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.player.Equipment
import com.github.retrooper.packetevents.protocol.player.UserProfile
import net.kyori.adventure.text.Component
import org.bukkit.entity.EntityType
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * What one player sees of one NPC: the look as resolved for them and everything the packet
 * listener needs to rewrite that entity's packets (built on the main thread, read on netty's).
 *
 * @param profile the made-up player profile of a player-shaped look (null otherwise)
 * @param team the scoreboard team holding the NPC for a glow colour (null: none)
 */
data class Disguise(
    val npcId: Int,
    val entityUuid: UUID,
    val realType: EntityType,
    val type: EntityType,
    val look: NpcLookSettings,
    val name: Component?,
    val fingerprint: String,
    val extras: LookMetadata.Extras,
    val metadata: List<EntityData<*>>,
    val equipment: List<Equipment>,
    val profile: UserProfile?,
    val team: String?,
    val width: Double,
    val height: Double,
) {
    val sameType: Boolean get() = type == realType && profile == null
}

/** Viewer → entity id → disguise. Written on the main thread, read from any thread. */
class Disguises {

    private val byViewer = ConcurrentHashMap<UUID, ConcurrentHashMap<Int, Disguise>>()

    /** Entries put or touched since [beginPass]; main thread only. */
    private val seen = HashSet<Pair<UUID, Int>>()

    fun get(viewer: UUID, entityId: Int): Disguise? = byViewer[viewer]?.get(entityId)

    fun put(viewer: UUID, entityId: Int, d: Disguise) {
        byViewer.computeIfAbsent(viewer) { ConcurrentHashMap() }[entityId] = d
        seen.add(viewer to entityId)
    }

    fun beginPass() = seen.clear()

    fun touch(viewer: UUID, entityId: Int) {
        seen.add(viewer to entityId)
    }

    /** Removes and returns the entries neither put nor touched since [beginPass]. */
    fun endPass(): List<Triple<UUID, Int, Disguise>> {
        val gone = ArrayList<Triple<UUID, Int, Disguise>>()
        for ((viewer, entries) in byViewer) {
            val it = entries.entries.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if ((viewer to e.key) in seen) continue
                gone.add(Triple(viewer, e.key, e.value))
                it.remove()
            }
            if (entries.isEmpty()) byViewer.remove(viewer, entries)
        }
        return gone
    }

    /** Removes and returns one entry (a look that stopped passing goes at once, not at the end of the pass). */
    fun remove(viewer: UUID, entityId: Int): Disguise? {
        val entries = byViewer[viewer] ?: return null
        val d = entries.remove(entityId)
        if (entries.isEmpty()) byViewer.remove(viewer, entries)
        return d
    }

    /**
     * Whether another of [viewer]'s disguises uses the profile [uuid]: after an NPC respawns it has a
     * new entity id but the same profile, and the old entry's clean-up must not remove its info.
     */
    fun profileInUse(viewer: UUID, uuid: UUID, exceptEntityId: Int): Boolean =
        byViewer[viewer]?.any { (id, d) -> id != exceptEntityId && d.profile?.uuid == uuid } == true

    /** Removes and returns everything one viewer had (quit, respawn, world change). */
    fun forget(viewer: UUID): List<Pair<Int, Disguise>> =
        byViewer.remove(viewer)?.map { it.key to it.value } ?: emptyList()

    /** Every viewer's entries (for [NpcLookManager.skinReady]). */
    fun all(): List<Triple<UUID, Int, Disguise>> =
        byViewer.flatMap { (viewer, entries) -> entries.map { Triple(viewer, it.key, it.value) } }
}
