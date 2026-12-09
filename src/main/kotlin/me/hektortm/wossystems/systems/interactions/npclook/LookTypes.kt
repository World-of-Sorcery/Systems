package me.hektortm.wossystems.systems.interactions.npclook

import io.github.retrooper.packetevents.util.SpigotConversionUtil
import org.bukkit.Bukkit
import org.bukkit.World
import org.bukkit.entity.Ageable
import org.bukkit.entity.EntityType
import org.bukkit.entity.LivingEntity
import java.util.concurrent.ConcurrentHashMap

/** Which entity types an NPC may be shown as, and what the disguise needs to know about them. */
object LookTypes {

    private val REFUSED = setOf(EntityType.ARMOR_STAND, EntityType.ENDER_DRAGON)

    /** Natural width and height per (type, baby), measured once. */
    private val sizes = ConcurrentHashMap<Pair<EntityType, Boolean>, Pair<Double, Double>>()

    /** The type a look's `type` names: a living type or `player`, not an armour stand or the ender dragon. */
    fun resolve(name: String?): EntityType? {
        var n = name?.trim()?.lowercase() ?: return null
        if (n.contains(':')) {
            if (!n.startsWith("minecraft:")) return null
            n = n.removePrefix("minecraft:")
        }
        if (n.isEmpty()) return null
        val type = EntityType.entries.firstOrNull { it != EntityType.UNKNOWN && it.name.lowercase() == n } ?: return null
        if (type in REFUSED) return null
        return if (type == EntityType.PLAYER || type.isAlive) type else null
    }

    /**
     * Where the type keeps its baby flag and which type-specific data it takes. [minecraftVersion]
     * (the running server's) is asked only for a player, whose skin parts moved in 1.21.9.
     */
    fun extras(type: EntityType, minecraftVersion: () -> String = { Bukkit.getMinecraftVersion() }): LookMetadata.Extras {
        val kind = when (type) {
            EntityType.VILLAGER -> LookMetadata.Kind.VILLAGER
            EntityType.SHEEP -> LookMetadata.Kind.SHEEP
            EntityType.HORSE -> LookMetadata.Kind.HORSE
            EntityType.PLAYER -> LookMetadata.Kind.PLAYER
            else -> LookMetadata.Kind.OTHER
        }
        val baby = when {
            type == EntityType.PIGLIN -> 17 // 16 is "immune to zombification"
            type == EntityType.PIGLIN_BRUTE -> null // Ageable in Bukkit, but never a baby
            type.entityClass?.let { Ageable::class.java.isAssignableFrom(it) } == true -> 16
            else -> null
        }
        val skinParts = if (type == EntityType.PLAYER) LookMetadata.playerSkinParts(minecraftVersion()) else null
        return LookMetadata.Extras(baby, kind, skinParts)
    }

    /**
     * Width and height of [type] (a baby when [baby]), times [scale]. Measured on an entity
     * made with [World.createEntity] and never added to the world. Main thread.
     */
    fun size(world: World, type: EntityType, baby: Boolean, scale: Double): Pair<Double, Double> {
        val (w, h) = sizes.getOrPut(type to baby) {
            if (type == EntityType.PLAYER) return@getOrPut 0.6 to 1.8
            val e = world.createEntity(world.spawnLocation, type.entityClass ?: return@getOrPut 0.6 to 1.8)
            if (baby && e is Ageable) e.setBaby()
            val box = e.boundingBox
            box.widthX to box.height
        }
        return w * scale to h * scale
    }

    /** The PacketEvents type for a spawn packet. */
    fun packetType(type: EntityType) = SpigotConversionUtil.fromBukkitEntityType(type)

    /** The NPC's whole current entity data, as the server would send it at a spawn. Main thread. */
    fun currentData(entity: LivingEntity) = SpigotConversionUtil.getEntityMetadata(entity)
}
