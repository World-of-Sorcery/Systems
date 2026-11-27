package me.hektortm.wossystems.systems.magic.cast

import org.bukkit.FluidCollisionMode
import org.bukkit.Location
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player

/**
 * Reads where a caster aims: a ray trace from their eyes along their look direction,
 * stopping at the first block or living entity (ignoring caster and NPCs).
 */
object Aim {

    @JvmRecord
    data class Hit(val point: Location, val entity: LivingEntity?)

    @JvmStatic
    fun of(caster: Player, range: Double): Hit {
        val eye = caster.eyeLocation
        val world = eye.world ?: return Hit(eye.clone(), null)
        val dir = eye.direction.normalize()
        val result = world.rayTrace(eye, dir, range, FluidCollisionMode.NEVER, true, 0.2) { e ->
            e is LivingEntity && e !== caster && !e.hasMetadata("NPC")
        }
        if (result != null) {
            val point = result.hitPosition.toLocation(world)
            val hitEntity = result.hitEntity
            val target = if (hitEntity is LivingEntity && hitEntity !== caster && !hitEntity.hasMetadata("NPC")) hitEntity else null
            return Hit(point, target)
        }
        return Hit(eye.clone().add(dir.multiply(range)), null)
    }
}
