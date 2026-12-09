package me.hektortm.wossystems.systems.citems

import me.hektortm.wossystems.database.DAOHub
import org.bukkit.Color
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Particle
import org.bukkit.entity.Display
import org.bukkit.entity.ItemDisplay
import org.bukkit.entity.Player
import org.bukkit.persistence.PersistentDataType
import org.bukkit.util.Transformation
import org.joml.AxisAngle4f
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin

class CitemDisplays(private val hub: DAOHub) {

    /** Removes the item displays standing exactly at `location` (looked for in its chunk only). */
    fun removeEntityAtLocation(location: Location) {
        for (entity in location.chunk.entities) {
            if (entity is ItemDisplay && entity.location == location) entity.remove()
        }
    }

    /** The saved placeholder values of the frozen item shown by the display at `location`, or null. */
    fun frozenValuesAt(location: Location): String? =
        location.chunk.entities
            .firstOrNull { it is ItemDisplay && it.location == location }
            ?.persistentDataContainer?.get(Keys.FROZEN_VALUES.get(), PersistentDataType.STRING)

    /** The numbers of the values of the item shown by the display at `location` ([Keys.VALUES]), or null. */
    fun valuesAt(location: Location): String? =
        location.chunk.entities
            .firstOrNull { it is ItemDisplay && it.location == location }
            ?.persistentDataContainer?.get(Keys.VALUES.get(), PersistentDataType.STRING)

    /**
     * Places the custom item `id` as a display. `frozenValues` (the placed item's saved
     * placeholder values) and `values` (its value numbers) are kept on the display, so picking
     * it up gives them back.
     */
    fun spawnItemDisplay(blockLocation: Location?, id: String?, p: Player, frozenValues: String?, values: String?) {
        val item = hub.citemDAO.getCitem(id)
        if (blockLocation == null || item == null) {
            println("Spawn location or item is null!")
            return
        }

        val world = blockLocation.world
        if (world == null) {
            println("World is null!")
            return
        }
        val displayLocation = blockLocation.clone().add(0.5, 0.51, 0.5)
        // Placed facing the player, in 45° steps
        displayLocation.yaw = CitemRules.facingYaw(p.location.yaw)
        // Spawn the ItemDisplay entity
        val itemDisplay = blockLocation.world.spawn(displayLocation, ItemDisplay::class.java) { entity ->
            entity.setItemStack(item)
            entity.itemDisplayTransform = ItemDisplay.ItemDisplayTransform.NONE
            // The bright flag: always fully lit, never dark from the light where it stands.
            if (CitemTags.isSet(item, Keys.BRIGHT)) entity.brightness = Display.Brightness(15, 15)
            if (frozenValues != null) {
                entity.persistentDataContainer.set(Keys.FROZEN_VALUES.get(), PersistentDataType.STRING, frozenValues)
            }
            if (values != null) {
                entity.persistentDataContainer.set(Keys.VALUES.get(), PersistentDataType.STRING, values)
            }
        }

        itemDisplay.transformation = Transformation(
            Vector3f(),
            AxisAngle4f(),
            Vector3f(1f, 1f, 1f),
            AxisAngle4f(),
        )

        hub.citemDAO.createItemDisplay(id!!, p.uniqueId, blockLocation, displayLocation, p.gameMode == GameMode.CREATIVE)
    }

    fun spawnPickupParticle(location: Location) {
        val world = location.world ?: return

        // 🔹 Number of particles & effect radius
        val particleCount = 30
        val radius = 0.7

        for (i in 0 until particleCount) {
            val angle = (2 * Math.PI * i) / particleCount
            val xOffset = cos(angle) * radius + 0.5
            val zOffset = sin(angle) * radius + 0.5

            val particleLoc = location.clone().add(xOffset, i * 0.04, zOffset)

            // 🔥 Use Redstone particle with color
            val dustOptions = Particle.DustOptions(Color.fromRGB(255, 215, 0), 1.2f) // Gold effect

            world.spawnParticle(Particle.DUST, particleLoc, 1, dustOptions)
        }

        // 🌟 Extra sparkle effect
        world.spawnParticle(Particle.CRIT, location.clone().add(0.5, 0.5, 0.5), 15, 0.3, 0.3, 0.3, 0.1)
    }
}
