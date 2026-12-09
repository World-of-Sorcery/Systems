package me.hektortm.wossystems.systems.magic.cast

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes
import com.github.retrooper.packetevents.protocol.player.User
import com.github.retrooper.packetevents.util.Quaternion4f
import com.github.retrooper.packetevents.util.Vector3d
import com.github.retrooper.packetevents.util.Vector3f
import com.github.retrooper.packetevents.wrapper.PacketWrapper
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity
import io.github.retrooper.packetevents.util.SpigotConversionUtil
import me.hektortm.wossystems.systems.interactions.DisplayRules
import me.hektortm.wossystems.systems.interactions.DisplaySettings.Vec3
import me.hektortm.wossystems.systems.interactions.Packets
import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitRunnable
import java.util.Optional
import java.util.UUID
import java.util.function.Supplier
import com.github.retrooper.packetevents.protocol.item.ItemStack as PacketItem

/**
 * The Display effect (more-nodes spec §4.4): an item, block or text display entity sent
 * only as packets to the players near it, spinning, growing and following as set.
 */
class SpellDisplays(private val plugin: Plugin, private val litter: SpellLitter) {

    /**
     * What a display shows and how (2026-11-03: all of Minecraft's display settings). `item` (+ `model`,
     * `itemTransform`) / `block` (with states) / `text` by `kind`; text already filled in.
     * `stretch` multiplies `scale` per axis; `tilt` is degrees around x, y, z; `offset` the
     * translation; `brightness` packed, or -1 for the world's light; colours are #RRGGBB or "".
     * `head`: a player head item's texture (link or base64 value), "" for none.
     */
    data class DisplayLook(
        val kind: String, val item: String, val model: String, val itemTransform: String, val block: String, val text: String,
        val textStyle: TextStyle, val scale: Double, val stretch: Vec3, val tilt: Vec3, val offset: Vec3, val up: Double, val spin: Double,
        val spinAxis: Char, val billboard: String, val grow: String, val glow: Boolean, val glowColor: String, val brightness: Int,
        val viewRange: Float, val shadowRadius: Float, val shadowStrength: Float, val seconds: Double,
        val head: String = "",
    )

    /** A text display's look: line width (pixels), background ARGB, text opacity, style flags. */
    data class TextStyle(val lineWidth: Int, val background: Int, val opacity: Int, val flags: Byte) {
        companion object {
            val PLAIN = TextStyle(200, 0x40000000, 255, 0.toByte())
        }
    }

    /**
     * A display entity sent to the players within 64 blocks of [at] for its seconds,
     * spinning / growing as set; [follow] (null: stays) gives where to keep it each step,
     * and which way it turns (its yaw).
     */
    fun show(at: Location, look: DisplayLook, follow: Supplier<Location?>?) {
        val w = at.world ?: return
        val content = content(look) ?: return
        val type = when (look.kind) {
            "block" -> EntityTypes.BLOCK_DISPLAY
            "text" -> EntityTypes.TEXT_DISPLAY
            else -> EntityTypes.ITEM_DISPLAY
        }
        val viewers = w.players.filter { it.location.distanceSquared(at) <= VIEW * VIEW }.mapNotNull { Packets.user(it) }
        if (viewers.isEmpty()) return
        @Suppress("DEPRECATION") // nextEntityId: a free id for an entity that only exists as packets
        val id = Bukkit.getUnsafe().nextEntityId()
        val start = at.clone().add(0.0, look.up, 0.0)
        val first = firstData(look, content)
        for (u in viewers) {
            send(
                u, WrapperPlayServerSpawnEntity(
                    id, Optional.of(UUID.randomUUID()), type,
                    Vector3d(start.x, start.y, start.z), 0f, if (follow == null) 0f else start.yaw, 0f, 0, Optional.empty(),
                ),
            )
            send(u, WrapperPlayServerEntityMetadata(id, first))
        }
        val life = maxOf(1L, Math.round(look.seconds * 20)).toInt()
        object : BukkitRunnable() {
            var age = 0

            override fun run() {
                age += STEP
                if (age >= life) {
                    cancel()
                    for (u in viewers) send(u, WrapperPlayServerDestroyEntities(id))
                    return
                }
                if (look.spin != 0.0 || "none" != look.grow) {
                    val data = pose(look, age / 20.0, age.toDouble() / life)
                    for (u in viewers) send(u, WrapperPlayServerEntityMetadata(id, data))
                }
                val to = follow?.get()
                if (to != null && to.world === w) {
                    for (u in viewers) send(u, WrapperPlayServerEntityTeleport(id, Vector3d(to.x, to.y + look.up, to.z), to.yaw, 0f, false))
                }
            }
        }.runTaskTimer(plugin, STEP.toLong(), STEP.toLong())
    }

    /** What the display shows, as its packet value; null (logged) when it can't be read. */
    private fun content(look: DisplayLook): Any? =
        try {
            when (look.kind) {
                "block" -> SpellFx.blockData(look.block)?.let { SpigotConversionUtil.fromBukkitBlockData(it).globalId }
                "text" -> ColorText.component(look.text)
                else -> litter.modelled(look.item, look.model, look.head)?.let { SpigotConversionUtil.fromBukkitItemStack(it) }
            }
        } catch (e: RuntimeException) {
            plugin.logger.warning("[Magic] display can't be shown: " + e.message)
            null
        }

    private fun send(u: User, packet: PacketWrapper<*>) {
        try {
            u.sendPacket(packet)
        } catch (e: RuntimeException) {
            plugin.logger.warning("[Magic] a display packet could not be sent: $e")
        }
    }

    companion object {
        /** Players this close see a display. */
        private const val VIEW = 64.0

        /** Ticks between two updates (the client eases between them). */
        private const val STEP = 2

        // Metadata indexes of display entities (Minecraft 1.21.x), as in interactions/DisplayManager.
        private const val META_FLAGS = 0
        private const val META_INTERPOLATION_DELAY = 8
        private const val META_INTERPOLATION_DURATION = 9
        private const val META_TELEPORT_DURATION = 10
        private const val META_TRANSLATION = 11
        private const val META_SCALE = 12
        private const val META_LEFT_ROTATION = 13
        private const val META_BILLBOARD = 15
        private const val META_BRIGHTNESS = 16
        private const val META_VIEW_RANGE = 17
        private const val META_SHADOW_RADIUS = 18
        private const val META_SHADOW_STRENGTH = 19
        private const val META_GLOW_COLOR = 22
        private const val META_CONTENT = 23
        private const val META_ITEM_DISPLAY = 24
        private const val META_LINE_WIDTH = 24
        private const val META_BACKGROUND = 25
        private const val META_TEXT_OPACITY = 26
        private const val META_TEXT_FLAGS = 27
        private const val FLAG_GLOWING: Byte = 0x40
        private const val TEXT_SHADOW = 0x01
        private const val TEXT_SEE_THROUGH = 0x02
        private const val TEXT_DEFAULT_BACKGROUND = 0x04
        private const val TEXT_ALIGN_LEFT = 0x08
        private const val TEXT_ALIGN_RIGHT = 0x10

        /** Everything sent when the display appears: its looks, what it shows, and its first pose. */
        private fun firstData(look: DisplayLook, content: Any): List<EntityData<*>> {
            val first = ArrayList<EntityData<*>>()
            val glowColor = SpellVisuals.rgb(look.glowColor)
            if (look.glow && "text" != look.kind) first.add(EntityData(META_FLAGS, EntityDataTypes.BYTE, FLAG_GLOWING))
            if (look.glow && glowColor >= 0) first.add(EntityData(META_GLOW_COLOR, EntityDataTypes.INT, glowColor))
            first.add(EntityData(META_BILLBOARD, EntityDataTypes.BYTE, billboard(look.billboard)))
            first.add(EntityData(META_TELEPORT_DURATION, EntityDataTypes.INT, STEP))
            val offset = look.offset
            first.add(EntityData(META_TRANSLATION, EntityDataTypes.VECTOR3F, Vector3f(offset.x.toFloat(), offset.y.toFloat(), offset.z.toFloat())))
            if (look.brightness >= 0) first.add(EntityData(META_BRIGHTNESS, EntityDataTypes.INT, look.brightness))
            first.add(EntityData(META_VIEW_RANGE, EntityDataTypes.FLOAT, look.viewRange))
            first.add(EntityData(META_SHADOW_RADIUS, EntityDataTypes.FLOAT, look.shadowRadius))
            first.add(EntityData(META_SHADOW_STRENGTH, EntityDataTypes.FLOAT, look.shadowStrength))
            when (look.kind) {
                "block" -> first.add(EntityData(META_CONTENT, EntityDataTypes.BLOCK_STATE, content as Int))
                "text" -> {
                    val style = look.textStyle
                    first.add(EntityData(META_CONTENT, EntityDataTypes.ADV_COMPONENT, content as Component))
                    first.add(EntityData(META_LINE_WIDTH, EntityDataTypes.INT, style.lineWidth))
                    first.add(EntityData(META_BACKGROUND, EntityDataTypes.INT, style.background))
                    first.add(EntityData(META_TEXT_OPACITY, EntityDataTypes.BYTE, style.opacity.toByte()))
                    first.add(EntityData(META_TEXT_FLAGS, EntityDataTypes.BYTE, style.flags))
                }
                else -> {
                    first.add(EntityData(META_CONTENT, EntityDataTypes.ITEMSTACK, content as PacketItem))
                    first.add(EntityData(META_ITEM_DISPLAY, EntityDataTypes.BYTE, DisplayRules.itemDisplay(look.itemTransform)))
                }
            }
            first.addAll(pose(look, 0.0, 0.0))
            return first
        }

        /** The style flags byte of a text display. */
        fun textFlags(shadow: Boolean, seeThrough: Boolean, defaultBackground: Boolean, align: String): Byte {
            var f = (if (shadow) TEXT_SHADOW else 0) or (if (seeThrough) TEXT_SEE_THROUGH else 0) or
                (if (defaultBackground) TEXT_DEFAULT_BACKGROUND else 0)
            if ("left" == align) f = f or TEXT_ALIGN_LEFT
            else if ("right" == align) f = f or TEXT_ALIGN_RIGHT
            return f.toByte()
        }

        /** A text background as ARGB: [hex] ("": black, Minecraft's default) at [opacity] 0–255. */
        fun background(hex: String, opacity: Int): Int {
            val rgb = maxOf(0, SpellVisuals.rgb(hex))
            return (maxOf(0, minOf(255, opacity)) shl 24) or rgb
        }

        /** Fixed light (0–15 each) packed for the client, or -1: lit by the world. */
        fun brightness(mode: String, block: Int, sky: Int): Int =
            if ("fixed" == mode) DisplayRules.packBrightness(maxOf(0, minOf(15, block)), maxOf(0, minOf(15, sky))) else -1

        /** The display's rotation at [t] seconds: its tilt, then its spin around the chosen axis. */
        fun rotation(look: DisplayLook, t: Double): DisplayRules.Quat {
            val tilt = DisplayRules.fromDegrees(look.tilt)
            return if (look.spin == 0.0) tilt else DisplayRules.multiply(DisplayRules.turn(look.spinAxis, look.spin * t), tilt)
        }

        /** The scale factor of a growing display, [life] 0–1 through its time. */
        fun growScale(grow: String, life: Double): Double = when (grow) {
            "out" -> life
            "in" -> 1 - life
            else -> 1.0
        }

        /** The billboard byte of a display: fixed 0, vertical 1, horizontal 2, center 3. */
        fun billboard(mode: String): Byte = DisplayRules.billboard(mode)

        /** Scale (stretched per axis) and rotation (tilt, then spin) at [t] seconds, [life] (0–1) through, eased by the client over one step. */
        private fun pose(look: DisplayLook, t: Double, life: Double): List<EntityData<*>> {
            val s = look.scale * growScale(look.grow, life)
            val k = look.stretch
            val q = rotation(look, t)
            return listOf(
                EntityData(META_INTERPOLATION_DELAY, EntityDataTypes.INT, 0),
                EntityData(META_INTERPOLATION_DURATION, EntityDataTypes.INT, STEP),
                EntityData(META_SCALE, EntityDataTypes.VECTOR3F, Vector3f((s * k.x).toFloat(), (s * k.y).toFloat(), (s * k.z).toFloat())),
                EntityData(META_LEFT_ROTATION, EntityDataTypes.QUATERNION, Quaternion4f(q.x, q.y, q.z, q.w)),
            )
        }
    }
}
