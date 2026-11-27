package me.hektortm.wossystems.systems.quests

import me.hektortm.wossystems.database.DAOHub
import net.citizensnpcs.api.CitizensAPI
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player

/**
 * Where things are in the world for the quest engine: the block or NPC an
 * interaction key names, and the nearest place an interaction is bound to
 * (a block, an NPC, a placed custom item).
 */
class QuestPlaces(private val hub: DAOHub) {

    /** Every place the interaction is bound to (blocks, NPCs, placed items). */
    fun placesOf(interactionId: String): List<Location> {
        val out = ArrayList(hub.interactionDAO.blocksOf(interactionId))
        for (npc in hub.interactionDAO.npcsOf(interactionId)) {
            npcLocation(npc.toString())?.let { out.add(it) }
        }
        for (a in hub.citemDAO.placedActions()) {
            if (interactionId == a.interactionId) out.add(a.block)
        }
        return out
    }

    /** The place of the interaction nearest the player in their world, within range; null when none. */
    fun nearest(p: Player, interactionId: String): Location? {
        var best: Location? = null
        var bestDist = RANGE * RANGE
        for (l in placesOf(interactionId)) {
            if (l.world == null || l.world != p.world) continue
            val d = l.distanceSquared(p.location)
            if (d < bestDist) {
                bestDist = d
                best = l
            }
        }
        return best
    }

    companion object {
        /** How far a step's target is looked for around the player. */
        private const val RANGE = 48.0

        /** The location of an interaction key: "block:world:x:y:z" or "npc:7"; null when it can't be found. */
        @JvmStatic
        fun ofKey(key: String?): Location? {
            if (key == null) return null
            if (key.startsWith("npc:")) return npcLocation(key.substring(4))
            if (!key.startsWith("block:")) return null
            val p = key.substring(6).split(":")
            if (p.size < 4) return null
            val w = Bukkit.getWorld(p[0]) ?: return null
            return try {
                Location(w, p[1].toDouble(), p[2].toDouble(), p[3].toDouble())
            } catch (e: NumberFormatException) {
                null
            }
        }

        private fun npcLocation(id: String): Location? =
            try {
                val npc = CitizensAPI.getNPCRegistry().getById(id.toInt())
                if (npc == null || !npc.isSpawned || npc.entity == null) null else npc.entity.location
            } catch (e: RuntimeException) {
                null // Citizens missing or a bad id
            }
    }
}
