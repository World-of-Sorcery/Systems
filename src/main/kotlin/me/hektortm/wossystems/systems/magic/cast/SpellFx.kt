package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.WandRules
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Particle
import org.bukkit.Registry
import org.bukkit.block.data.BlockData
import org.bukkit.inventory.ItemStack
import java.util.Locale

/** Particles and sounds of spells, by the ids staff type in the portal. */
object SpellFx {

    @JvmStatic
    fun key(id: String?): NamespacedKey? {
        if (id.isNullOrBlank()) return null
        val s = id.lowercase(Locale.ROOT).trim()
        return NamespacedKey.fromString(if (s.contains(":")) s else "minecraft:$s")
    }

    /**
     * Particles at a point. Coloured kinds (dust …) take `colorHex`; a particle that
     * needs other data (a block, an item) is not drawn rather than throw.
     */
    @JvmStatic
    fun particle(at: Location, id: String, colorHex: String, count: Int, spread: Double) {
        brush(Look(id, colorHex, "", 1.1f, "", 0.0))?.draw(at, 0.0, count, spread)
    }

    /**
     * How particles look: the id, a colour (#RRGGBB; "wand" is resolved by the caller), a
     * second colour ("" for none), the dust size, a block / item id for particles showing
     * one, and the drift speed.
     */
    @JvmRecord
    data class Look(val id: String, val color: String, val color2: String?, val size: Float, val material: String, val speed: Double)

    /** A [Look] resolved once, drawn at many points. */
    class Brush internal constructor(
        private val particle: Particle,
        private val type: Class<*>,
        private val from: Color,
        private val to: Color?,
        private val size: Float,
        private val fixed: Any?,
        private val speed: Double,
    ) {
        /** Draws at `at`; `along` (0 to 1) is how far the colour has faded to the second one. */
        fun draw(at: Location, along: Double, count: Int, spread: Double) {
            val world = at.world ?: return
            val data: Any? = when (type) {
                Particle.DustOptions::class.java -> Particle.DustOptions(mix(along), size)
                Particle.DustTransition::class.java -> Particle.DustTransition(from, to ?: from, size)
                Color::class.java -> mix(along)
                else -> fixed
            }
            world.spawnParticle(particle, at, maxOf(1, count), spread, spread, spread, speed, data)
        }

        private fun mix(along: Double): Color {
            if (to == null || along <= 0) return from
            val f = minOf(1.0, along)
            return Color.fromRGB(
                Math.round(from.red + (to.red - from.red) * f).toInt(),
                Math.round(from.green + (to.green - from.green) * f).toInt(),
                Math.round(from.blue + (to.blue - from.blue) * f).toInt(),
            )
        }
    }

    /** The brush of a look, or null when the particle is unknown or needs data the look can't give. */
    @JvmStatic
    fun brush(look: Look): Brush? {
        val key = key(look.id) ?: return null
        val p = Registry.PARTICLE_TYPE.get(key) ?: return null
        val type = p.dataType
        val from = Color.fromRGB(WandRules.rgb(look.color))
        val to = if (look.color2.isNullOrBlank()) null else Color.fromRGB(WandRules.rgb(look.color2))
        var fixed: Any? = null
        if (type == BlockData::class.java || type == ItemStack::class.java) {
            val m = key(look.material)
            val mat = (if (m == null) null else Material.matchMaterial(m.toString())) ?: return null
            if (type == BlockData::class.java) {
                if (!mat.isBlock) return null
                fixed = mat.createBlockData()
            } else {
                if (!mat.isItem) return null
                fixed = ItemStack(mat)
            }
        } else if (type == Float::class.javaObjectType) {
            fixed = 0f
        } else if (type == Int::class.javaObjectType) {
            fixed = 0
        } else if (type != Void::class.java && type != Particle.DustOptions::class.java &&
            type != Particle.DustTransition::class.java && type != Color::class.java
        ) {
            return null
        }
        return Brush(p, type, from, to, look.size, fixed, look.speed)
    }

    @JvmStatic
    fun sound(at: Location, id: String, volume: Float, pitch: Float) {
        val key = key(id) ?: return
        val world = at.world ?: return
        world.playSound(at, key.toString(), volume, pitch)
    }

    /**
     * A block with optional states as staff write it (`minecraft:oak_stairs[facing=north]`).
     * States the block doesn't have give its default look; null for an unknown id or an item
     * that is no block.
     */
    @JvmStatic
    fun blockData(spec: String?): BlockData? {
        if (spec.isNullOrBlank()) return null
        val s = spec.trim().lowercase(Locale.ROOT)
        try {
            val data = Bukkit.createBlockData(s)
            if (data.material.isBlock) return data
        } catch (wrongStates: IllegalArgumentException) {
            // below: the block without its states
        }
        val states = s.indexOf('[')
        val m = Material.matchMaterial(if (states < 0) s else s.substring(0, states))
        return if (m == null || !m.isBlock) null else m.createBlockData()
    }
}
