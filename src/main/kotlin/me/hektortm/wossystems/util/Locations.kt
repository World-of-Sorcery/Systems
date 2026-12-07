package me.hektortm.wossystems.util

import me.hektortm.wossystems.WoSSystems
import org.bukkit.Bukkit
import org.bukkit.Location
import java.util.logging.Level

/**
 * Locations as stored text: `world,x,y,z,yaw,pitch` (yaw and pitch optional when reading).
 * This form is in `inter_blocks` / `placed_citems` and was transformed by the T12 Postgres
 * migration, so it must not change.
 */
object Locations {

    @JvmStatic
    fun serialize(loc: Location): String =
        loc.world!!.name + "," + loc.x + "," + loc.y + "," + loc.z + "," + loc.yaw + "," + loc.pitch

    /**
     * The location the text names, or `null` when the text is missing or malformed, or its
     * world is not loaded (logged as a warning).
     */
    @JvmStatic
    fun parse(text: String?): Location? {
        try {
            // Java's split semantics: trailing empty parts are dropped
            val parts = text!!.split(",").dropLastWhile { it.isEmpty() }
            require(parts.size >= 4) { "Location string must have at least 4 parts: world,x,y,z" }

            val worldName = parts[0]
            val x = parts[1].toDouble()
            val y = parts[2].toDouble()
            val z = parts[3].toDouble()
            val yaw = if (parts.size > 4) parts[4].toFloat() else 0.0f
            val pitch = if (parts.size > 5) parts[5].toFloat() else 0.0f

            val world = Bukkit.getWorld(worldName)
                ?: throw IllegalArgumentException("World '$worldName' not found")
            return Location(world, x, y, z, yaw, pitch)
        } catch (e: Exception) {
            WoSSystems.instanceOrNull()?.logger?.log(Level.WARNING, "Failed to parse location string: $text", e)
            return null
        }
    }
}
