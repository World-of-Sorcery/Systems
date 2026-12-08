package me.hektortm.wossystems.systems.interactions

import com.destroystokyo.paper.profile.ProfileProperty
import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.util.Quaternion4f
import com.github.retrooper.packetevents.util.Vector3f
import io.github.retrooper.packetevents.util.SpigotConversionUtil
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.guis.GuiRules
import me.hektortm.wossystems.systems.guis.HeadProfiles
import me.hektortm.wossystems.systems.interactions.DisplayRules.Quat
import me.hektortm.wossystems.systems.interactions.DisplaySettings.Kind
import me.hektortm.wossystems.systems.interactions.DisplaySettings.Vec3
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import java.util.UUID

/**
 * What an interaction display shows and how it is drawn: the block state or item stack for a
 * player (a custom item, a vanilla item with its model, a head with its skin) and the entity
 * metadata of a display and of its animation keyframes. Where it stands and who sees it is
 * [DisplayManager]'s.
 *
 * @param warn tells the log once that a display can't be shown (display name, problem)
 */
class DisplayLooks(private val hub: DAOHub, private val warn: (String, String) -> Unit) {

    private val heads = HeadProfiles(WoSSystems.getInstance())

    /**
     * The block state id (an Integer) or the item stack to show to this player,
     * or null when the settings name something the server does not know.
     */
    fun content(player: Player, s: DisplaySettings, name: String): Any? {
        try {
            if (s.kind == Kind.BLOCK) {
                return SpigotConversionUtil.fromBukkitBlockData(Bukkit.createBlockData(s.block)).globalId
            }
            val item = if (s.kind == Kind.CITEM) hub.citemDAO.getCitem(s.citem) else vanillaItem(player, s, name)
            if (item == null) {
                warn(name, if (s.kind == Kind.CITEM) "unknown custom item '" + s.citem + "'" else "unknown item '" + s.item + "'")
                return null
            }
            return SpigotConversionUtil.fromBukkitItemStack(item)
        } catch (e: RuntimeException) {
            warn(name, "cannot be shown: " + e.message)
            return null
        }
    }

    /** A vanilla item with its model ("wos:" unless written with a namespace) or, for a player head, its skin. */
    private fun vanillaItem(player: Player, s: DisplaySettings, name: String): ItemStack? {
        val material = Material.matchMaterial(s.item)
        if (material == null || !material.isItem) return null
        val item = ItemStack(material)
        val meta = item.itemMeta ?: return item
        if (meta is SkullMeta) {
            applySkin(meta, player, s.head)
        } else if (s.itemModel.isNotEmpty()) {
            val model = GuiRules.resourceKey(s.itemModel, "wos")
            if (model == null) warn(name, "has an invalid item model '" + s.itemModel + "', ignored")
            else meta.itemModel = NamespacedKey(model.namespace, model.path)
        }
        item.itemMeta = meta
        return item
    }

    /**
     * A player head's skin, as in GUIs: a texture URL / base64 value or a player
     * name; placeholders are filled in, so {player_name} is the viewer's own head.
     */
    private fun applySkin(meta: SkullMeta, player: Player, head: String) {
        val skin = GuiRules.headSkin(WoSSystems.getInstance().placeholderResolver.resolvePlaceholders(head, player))
        if (skin is GuiRules.Owner) {
            meta.playerProfile = heads.profile(skin.name)
        } else if (skin is GuiRules.Texture) {
            val profile = Bukkit.createProfile(UUID.randomUUID())
            profile.setProperty(ProfileProperty("textures", skin.value))
            meta.playerProfile = profile
        }
    }

    /** The whole metadata of a new display, at its pose at `clock`. */
    fun metadata(s: DisplaySettings, content: Any, clock: Long): List<EntityData<*>> {
        val data = ArrayList<EntityData<*>>()
        val pose = DisplayRules.poseAt(s, clock)
        val right = DisplayRules.fromDegrees(s.rightRotationDeg)

        if (s.glowing) data.add(EntityData(META_FLAGS, EntityDataTypes.BYTE, FLAG_GLOWING))
        data.add(EntityData(META_TELEPORT_DURATION, EntityDataTypes.INT, TELEPORT_DURATION))
        data.add(EntityData(META_TRANSLATION, EntityDataTypes.VECTOR3F, vector(pose.translation)))
        data.add(EntityData(META_SCALE, EntityDataTypes.VECTOR3F, vector(s.scale)))
        data.add(EntityData(META_LEFT_ROTATION, EntityDataTypes.QUATERNION, quaternion(pose.leftRotation)))
        data.add(EntityData(META_RIGHT_ROTATION, EntityDataTypes.QUATERNION, quaternion(right)))
        data.add(EntityData(META_BILLBOARD, EntityDataTypes.BYTE, DisplayRules.billboard(s.billboard)))
        if (s.brightness != null) {
            data.add(EntityData(META_BRIGHTNESS, EntityDataTypes.INT, DisplayRules.packBrightness(s.brightness.block, s.brightness.sky)))
        }
        data.add(EntityData(META_VIEW_RANGE, EntityDataTypes.FLOAT, s.viewRange))
        data.add(EntityData(META_SHADOW_RADIUS, EntityDataTypes.FLOAT, s.shadowRadius))
        data.add(EntityData(META_SHADOW_STRENGTH, EntityDataTypes.FLOAT, s.shadowStrength))
        data.add(EntityData(META_WIDTH, EntityDataTypes.FLOAT, s.width))
        data.add(EntityData(META_HEIGHT, EntityDataTypes.FLOAT, s.height))
        if (s.glowColor != 0) data.add(EntityData(META_GLOW_COLOR, EntityDataTypes.INT, s.glowColor))

        if (content is Int) {
            data.add(EntityData(META_CONTENT, EntityDataTypes.BLOCK_STATE, content))
        } else {
            data.add(EntityData(META_CONTENT, EntityDataTypes.ITEMSTACK, content as com.github.retrooper.packetevents.protocol.item.ItemStack))
            data.add(EntityData(META_ITEM_DISPLAY, EntityDataTypes.BYTE, DisplayRules.itemDisplay(s.itemDisplay)))
        }
        return data
    }

    /** The metadata of one animation keyframe: where the display should be `interval` ticks after `clock`. */
    fun keyframe(s: DisplaySettings, clock: Long, interval: Int): List<EntityData<*>> {
        val pose = DisplayRules.poseAt(s, clock + interval)
        val data = ArrayList<EntityData<*>>()
        data.add(EntityData(META_INTERPOLATION_DELAY, EntityDataTypes.INT, 0))
        data.add(EntityData(META_INTERPOLATION_DURATION, EntityDataTypes.INT, interval))
        data.add(EntityData(META_TRANSLATION, EntityDataTypes.VECTOR3F, vector(pose.translation)))
        data.add(EntityData(META_LEFT_ROTATION, EntityDataTypes.QUATERNION, quaternion(pose.leftRotation)))
        return data
    }

    /** The metadata of the invisible click hitbox: as big as the touch box. */
    fun hitbox(s: DisplaySettings): List<EntityData<*>> = listOf(
        EntityData(META_HITBOX_WIDTH, EntityDataTypes.FLOAT, s.touch.width.toFloat()),
        EntityData(META_HITBOX_HEIGHT, EntityDataTypes.FLOAT, s.touch.height.toFloat()),
        EntityData(META_HITBOX_RESPONSIVE, EntityDataTypes.BOOLEAN, true),
    )

    private companion object {
        /** Ticks the client takes to slide a display after its NPC moved (the position is sent once a second). */
        const val TELEPORT_DURATION = 20

        // Metadata indexes of display entities (Minecraft 1.21.x).
        const val META_FLAGS = 0
        const val META_INTERPOLATION_DELAY = 8
        const val META_INTERPOLATION_DURATION = 9
        const val META_TELEPORT_DURATION = 10
        const val META_TRANSLATION = 11
        const val META_SCALE = 12
        const val META_LEFT_ROTATION = 13
        const val META_RIGHT_ROTATION = 14
        const val META_BILLBOARD = 15
        const val META_BRIGHTNESS = 16
        const val META_VIEW_RANGE = 17
        const val META_SHADOW_RADIUS = 18
        const val META_SHADOW_STRENGTH = 19
        const val META_WIDTH = 20
        const val META_HEIGHT = 21
        const val META_GLOW_COLOR = 22

        /** The item stack of an item display, the block state of a block display. */
        const val META_CONTENT = 23
        const val META_ITEM_DISPLAY = 24
        const val FLAG_GLOWING: Byte = 0x40

        // Metadata indexes of the interaction entity (the click hitbox).
        const val META_HITBOX_WIDTH = 8
        const val META_HITBOX_HEIGHT = 9
        const val META_HITBOX_RESPONSIVE = 10

        fun vector(v: Vec3): Vector3f = Vector3f(v.x.toFloat(), v.y.toFloat(), v.z.toFloat())

        fun quaternion(q: Quat): Quaternion4f = Quaternion4f(q.x, q.y, q.z, q.w)
    }
}
