package me.hektortm.wossystems.systems.interactions

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.condition.ConditionHandler
import me.hektortm.wossystems.condition.ConditionType
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.model.Interaction
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.Particle
import org.bukkit.entity.Player
import kotlin.math.cos
import kotlin.math.sin

class ParticleHandler(private val hub: DAOHub) {

    private val plugin: WoSSystems = WoSSystems.getPlugin(WoSSystems::class.java)
    private val conditionHandler: ConditionHandler = plugin.conditionHandler

    fun spawnParticlesForPlayer(player: Player, inter: Interaction, location: Location, npc: Boolean, key: InteractionKey?) {
        val particlesList = inter.particles
        if (particlesList.isEmpty()) return // No particles to spawn

        for (particles in particlesList) {
            // A row whose particle was never picked (NULL in the database) has nothing to show.
            if (particles.particle == null || particles.particle.isBlank()) continue
            @Suppress("DEPRECATION") // toLowerCase() with the default locale, as before
            val particleType = particles.particle.lowercase()
            val color = particles.particleColor
            val matchType = particles.matchType

            val conditionList = hub.conditionDAO.getConditions(ConditionType.PARTICLE, inter.interactionId + ":" + particles.particleId)

            if (conditionList.isNotEmpty()) {
                val shouldRun = if ("one".equals(matchType, ignoreCase = true)) {
                    conditionList.any { conditionHandler.evaluate(player, it, key) }
                } else {
                    conditionHandler.checkConditions(player, conditionList, key)
                }
                if (!shouldRun) continue
            }

            spawnParticles(player, location, particleType, color, npc)

            if (particles.behaviour != "continue") break
        }
    }

    private fun spawnParticles(player: Player, location: Location, type: String, color: String?, npc: Boolean) {
        if (npc) {
            when (type) {
                "redstone_dust" -> spawnAroundNPC(player, location, Particle.DUST, dust(color))
                "redstone_dust_circle" -> spawnRedstoneParticleCircle(player, location, color)
                "portal" -> spawnAroundNPC<Any>(player, location, Particle.PORTAL, null)
                "villager_happy" -> spawnAroundNPC<Any>(player, location, Particle.HAPPY_VILLAGER, null)
                "villager_happy_circle" -> spawnVillagerHappyCircleParticles(player, location)
                "flame" -> spawnAroundNPC<Any>(player, location, Particle.SMALL_FLAME, null)
                "totem" -> spawnAroundNPC<Any>(player, location, Particle.TOTEM_OF_UNDYING, null)
                "smoke" -> spawnAroundNPC<Any>(player, location, Particle.SMOKE, null)
                "explosion" -> spawnAroundNPC<Any>(player, location, Particle.EXPLOSION, null)
                "mycelium" -> spawnAroundNPC<Any>(player, location, Particle.MYCELIUM, null)
                else -> {} // Default behavior if the particle type is unknown
            }
        } else {
            when (type) {
                "redstone_dust" -> spawnAroundBlock(player, location, Particle.DUST, dust(color))
                "redstone_dust_circle" -> spawnRedstoneParticleCircle(player, location, color)
                "portal" -> spawnAroundBlock<Any>(player, location, Particle.PORTAL, null)
                "villager_happy" -> spawnAroundBlock<Any>(player, location, Particle.HAPPY_VILLAGER, null)
                "villager_happy_circle" -> spawnVillagerHappyCircleParticles(player, location)
                "flame" -> spawnAroundBlock<Any>(player, location, Particle.SMALL_FLAME, null)
                "totem" -> spawnAroundBlock<Any>(player, location, Particle.TOTEM_OF_UNDYING, null)
                "smoke" -> spawnAroundBlock<Any>(player, location, Particle.SMOKE, null)
                "explosion" -> spawnAroundBlock<Any>(player, location, Particle.EXPLOSION, null)
                "mycelium" -> spawnAroundBlock<Any>(player, location, Particle.MYCELIUM, null)
                else -> {} // Default behavior if the particle type is unknown
            }
        }
    }

    // One packet per effect: the client scatters the particles itself around the
    // point it is given. The spreads are those of the box / ring the particles
    // used to be sent in, one packet each.

    /** Particles around a block; `data` is null for particles that take none. */
    private fun <T> spawnAroundBlock(player: Player, location: Location, particle: Particle, data: T?) {
        player.spawnParticle(particle, location.x + 0.5, location.y + 0.5, location.z + 0.5, 18, 0.4, 0.3, 0.4, data)
    }

    /**
     * Particles around an NPC, over its whole height; `data` is null for particles that take none.
     * The location is not changed: the hologram, displays and debug labels drawn after it use the same
     * one, and moving it up here lifted them by a block whenever a particle row was shown.
     */
    private fun <T> spawnAroundNPC(player: Player, location: Location, particle: Particle, data: T?) {
        player.spawnParticle(particle, location.x, location.y + 1.0, location.z, 10, 0.35, 0.6, 0.35, data)
    }

    fun spawnVillagerHappyCircleParticles(player: Player, location: Location) {
        val count = 15 // Total number of particles
        val radius = 0.5 // Distance from the center of the block to spawn particles

        for (i in 0 until count) {
            val angle = Math.random() * Math.PI * 2 // Random angle for circular distribution
            val yOffset = Math.random() * 0.5 // Randomly offset particles a little above and below the center
            val xOffset = radius * cos(angle) + 0.5 // Calculate x offset
            val zOffset = radius * sin(angle) + 0.5 // Calculate z offset

            // Spawn the particle around the block, using the center of the block
            player.spawnParticle(Particle.HAPPY_VILLAGER, location.x + xOffset, location.y + yOffset, location.z + zOffset, 1)
        }
    }

    fun spawnRedstoneParticleCircle(player: Player, location: Location, colorHex: String?) {
        val count = 15 // Total number of particles
        val radius = 0.5 // Distance from the center of the block to spawn particles

        val dustOptions = dust(colorHex)

        for (i in 0 until count) {
            val angle = Math.random() * Math.PI * 2 // Random angle for circular distribution
            val yOffset = Math.random() * 0.5 // Randomly offset particles a little above and below the center
            val xOffset = radius * cos(angle) + 0.5 // Calculate x offset
            val zOffset = radius * sin(angle) + 0.5 // Calculate z offset

            // Spawn the particle around the block, using the center of the block
            player.spawnParticle(Particle.DUST, location.x + xOffset, location.y + yOffset, location.z + zOffset, 1, dustOptions)
        }
    }

    private companion object {
        private val HEX_COLOR = Regex("#[0-9A-Fa-f]{6}")

        /** "#RRGGBB" as dust; a missing or unreadable colour (none picked in the portal) is redstone red. */
        fun dust(colorHex: String?): Particle.DustOptions {
            var color = Color.RED
            if (colorHex != null && HEX_COLOR.matches(colorHex)) {
                color = Color.fromRGB(
                    colorHex.substring(1, 3).toInt(16),
                    colorHex.substring(3, 5).toInt(16),
                    colorHex.substring(5, 7).toInt(16),
                )
            }
            return Particle.DustOptions(color, 1.0f)
        }
    }
}
