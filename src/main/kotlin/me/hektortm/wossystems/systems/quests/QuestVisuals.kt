package me.hektortm.wossystems.systems.quests

import com.google.gson.JsonObject
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.DisplaySettings
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Particle
import org.bukkit.Registry
import org.bukkit.Sound
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.entity.ItemDisplay
import org.bukkit.entity.Player
import org.bukkit.entity.TextDisplay
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import org.bukkit.util.Transformation
import org.joml.AxisAngle4f
import org.joml.Vector3f
import java.util.Locale
import java.util.UUID

/** A quest text with `&` colour codes (holograms, hints, checkpoint messages) as a component. */
@Suppress("DEPRECATION") // translateAlternateColorCodes: the quest texts are legacy-formatted
internal fun legacyComponent(text: String?): Component =
    LegacyComponentSerializer.legacySection().deserialize(ChatColor.translateAlternateColorCodes('&', text ?: ""))

/**
 * What a player sees of their quests and sequences: a hologram over the next
 * thing to click, a pointer, the displays a sequence left standing, click
 * effects, waypoints. Only that player sees them: the display entities are
 * hidden by default and shown to them alone, and never saved with the world.
 */
class QuestVisuals(private val plugin: Plugin, private val hub: DAOHub) {

    /** Player → visual key ("<run>:<node>:holo") → entity. */
    private val shown = HashMap<UUID, MutableMap<String, Entity>>()

    private fun <T : Entity> spawn(p: Player, at: Location, type: Class<T>, setup: (T) -> Unit): T {
        val e = at.world.spawn(at, type) { x ->
            x.isVisibleByDefault = false
            x.isPersistent = false
            setup(x)
        }
        p.showEntity(plugin, e)
        return e
    }

    /** A hologram (created, or its text changed). */
    fun hologram(p: Player, key: String, at: Location, text: String) {
        val mine = shown.computeIfAbsent(p.uniqueId) { HashMap() }
        val old = mine[key]
        val component = legacyComponent(text)
        if (old is TextDisplay && old.isValid && old.world == at.world && old.location.distanceSquared(at) < 0.01) {
            old.text(component)
            return
        }
        old?.remove()
        mine[key] = spawn(p, at, TextDisplay::class.java) { td ->
            td.text(component)
            td.billboard = Display.Billboard.CENTER
            td.isShadowed = true
        }
    }

    /** A display a sequence step left standing at the anchor (block, item or custom item). */
    fun display(p: Player, key: String, anchor: Location, settings: JsonObject) {
        val mine = shown.computeIfAbsent(p.uniqueId) { HashMap() }
        val old = mine[key]
        if (old != null && old.isValid) return
        val s = DisplaySettings.parse(settings.toString())
        val at = anchor.clone().add(0.5 + s.offset.x, s.offset.y, 0.5 + s.offset.z)
        at.yaw = s.yaw
        val t = Transformation(
            Vector3f(s.translation.x.toFloat(), s.translation.y.toFloat(), s.translation.z.toFloat()),
            AxisAngle4f(), Vector3f(s.scale.x.toFloat(), s.scale.y.toFloat(), s.scale.z.toFloat()), AxisAngle4f())
        val e: Entity = try {
            if (s.kind == DisplaySettings.Kind.BLOCK) {
                spawn(p, at, BlockDisplay::class.java) { d ->
                    d.block = Bukkit.createBlockData(s.block)
                    d.transformation = t
                }
            } else {
                val item = itemOf(s)
                spawn(p, at, ItemDisplay::class.java) { d ->
                    d.setItemStack(item)
                    d.transformation = t
                }
            }
        } catch (ex: IllegalArgumentException) {
            plugin.logger.warning("[Quests] display '" + key + "' skipped: " + ex.message)
            return
        }
        mine[key] = e
    }

    private fun itemOf(s: DisplaySettings): ItemStack {
        if (s.kind == DisplaySettings.Kind.CITEM) {
            hub.citemDAO.getCitem(s.citem)?.let { return it }
        }
        return ItemStack(Material.matchMaterial(s.item) ?: Material.BARRIER)
    }

    /** Removes the player's visuals whose keys are not in `keep`. */
    fun retain(p: Player, keep: Set<String>) {
        val mine = shown[p.uniqueId] ?: return
        mine.entries.removeIf { e ->
            if (keep.contains(e.key) && e.value.isValid) return@removeIf false
            e.value.remove()
            true
        }
    }

    fun clearAll(p: Player) {
        shown.remove(p.uniqueId)?.values?.forEach { it.remove() }
    }

    fun shutdown() {
        shown.values.forEach { m -> m.values.forEach { it.remove() } }
        shown.clear()
    }

    /** A short column of particles over the next target. */
    fun pointer(p: Player, target: Location) {
        val base = target.clone().add(0.5, 1.2, 0.5)
        for (i in 0 until 4) p.spawnParticle(Particle.END_ROD, base.clone().add(0.0, i * 0.25, 0.0), 1, 0.0, 0.0, 0.0, 0.0)
    }

    /** The sound and particles of a click: right or wrong; the sequence's theme, else defaults. */
    fun effect(p: Player, at: Location, right: Boolean, sound: String, particle: String) {
        if ("none" == particle) return // the step switched its effect off
        val c = at.clone().add(0.5, 1.0, 0.5)
        val s = sound(sound, if (right) Sound.BLOCK_NOTE_BLOCK_PLING else Sound.ENTITY_VILLAGER_NO)
        p.playSound(c, s, 1f, if (right) 1.4f else 1f)
        val part = particle(particle, if (right) Particle.HAPPY_VILLAGER else Particle.SMOKE)
        p.spawnParticle(part, c, if (right) 8 else 4, 0.3, 0.2, 0.3, 0.0)
    }

    /** A dotted line from the player towards a waypoint (a few blocks of it). */
    fun waypoint(p: Player, to: Location) {
        if (to.world == null || to.world != p.world) return
        val from = p.eyeLocation
        val dir = to.clone().add(0.5, 0.5, 0.5).toVector().subtract(from.toVector())
        val length = dir.length()
        if (length < 2) return
        dir.normalize()
        var d = 1.5
        while (d < minOf(length, 9.0)) {
            p.spawnParticle(Particle.WAX_ON, from.clone().add(dir.clone().multiply(d)), 1, 0.0, 0.0, 0.0, 0.0)
            d += 1.0
        }
    }

    private companion object {
        fun sound(key: String?, fallback: Sound): Sound {
            if (key.isNullOrBlank()) return fallback
            return try {
                Registry.SOUNDS.get(NamespacedKey.fromString(key.trim().lowercase(Locale.ROOT))!!) ?: fallback
            } catch (e: RuntimeException) {
                fallback
            }
        }

        fun particle(key: String?, fallback: Particle): Particle {
            if (key.isNullOrBlank()) return fallback
            val name = key.trim().uppercase(Locale.ROOT).replace("MINECRAFT:", "")
            return try {
                val p = Particle.valueOf(name)
                // dust, block, item …: spawning them without their colour / block / item throws
                if (p.dataType == Void::class.java) p else fallback
            } catch (e: IllegalArgumentException) {
                fallback
            }
        }
    }
}
