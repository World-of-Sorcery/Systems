package me.hektortm.wossystems.systems.magic.cast

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes
import com.github.retrooper.packetevents.protocol.player.Equipment
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot
import com.github.retrooper.packetevents.protocol.player.User
import com.github.retrooper.packetevents.util.Quaternion4f
import com.github.retrooper.packetevents.util.Vector3d
import com.github.retrooper.packetevents.util.Vector3f
import com.github.retrooper.packetevents.wrapper.PacketWrapper
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity
import io.github.retrooper.packetevents.util.SpigotConversionUtil
import me.hektortm.wossystems.systems.interactions.DisplayRules
import me.hektortm.wossystems.systems.interactions.DisplaySettings.Vec3
import me.hektortm.wossystems.systems.magic.WandRules
import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.FireworkEffect
import org.bukkit.Location
import org.bukkit.SoundCategory
import org.bukkit.block.Block
import org.bukkit.block.BlockState
import org.bukkit.block.data.BlockData
import org.bukkit.entity.Firework
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitRunnable
import org.bukkit.scheduler.BukkitTask
import java.util.Optional
import java.util.UUID
import java.util.function.Supplier
import org.bukkit.inventory.EquipmentSlot as BukkitSlot
import com.github.retrooper.packetevents.protocol.item.ItemStack as PacketItem

/**
 * The looks-only effects (more-nodes spec §4.4): fireworks that never hurt, lightning
 * without damage, displays sent as packets, fake blocks only the nearby players see, and
 * worn items sent as equipment packets (2026-11-03 spec §2). Nothing here changes the world.
 */
class SpellVisuals(private val plugin: Plugin, private val litter: SpellLitter) : Listener {

    /** The running Wear of each entity's slot ("uuid:slot"): a newer one replaces it. */
    private val worn = HashMap<String, BukkitTask>()

    // ── firework, lightning ──

    /** A firework at `at` that bursts at once (`height` 0) or after rising a little; tagged so it hurts no one. */
    fun firework(at: Location, color: String, fade: String, style: String, flicker: Boolean, trail: Boolean, height: Double) {
        val w = at.world ?: return
        val rgb = rgb(color)
        val type = when (style) {
            "large_ball" -> FireworkEffect.Type.BALL_LARGE
            "star" -> FireworkEffect.Type.STAR
            "burst" -> FireworkEffect.Type.BURST
            "creeper" -> FireworkEffect.Type.CREEPER
            else -> FireworkEffect.Type.BALL
        }
        val b = FireworkEffect.builder().withColor(Color.fromRGB(if (rgb < 0) 0xFFFFFF else rgb)).with(type).flicker(flicker).trail(trail)
        if (rgb(fade) >= 0) b.withFade(Color.fromRGB(rgb(fade)))
        val fw = w.spawn(at, Firework::class.java) { f ->
            f.persistentDataContainer.set(SpellLitter.KEY, PersistentDataType.BYTE, 1.toByte())
            f.isPersistent = false
            val meta = f.fireworkMeta
            meta.addEffect(b.build())
            meta.power = 0
            f.fireworkMeta = meta
        }
        if (height <= 0) fw.detonate()
        else fw.ticksToDetonate = maxOf(1L, Math.round(height * 6)).toInt()
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onFireworkHit(e: EntityDamageByEntityEvent) {
        if (e.damager is Firework && SpellLitter.tagged(e.damager)) e.isCancelled = true
    }

    /** A strike that only looks and sounds like one. */
    fun lightning(at: Location) {
        at.world?.strikeLightningEffect(at)
    }

    // ── song ──

    /**
     * Song (2026-11-03): each note at its tick, where `follow` says (null: at `at`; the
     * last place once it gives none), on the Jukebox / Note Blocks volume. Heard by everyone near,
     * or only by the caster when `casterOnly`. Ends with its last note, or when the caster logs out.
     */
    fun song(at: Location, notes: List<Song.Note>, follow: Supplier<Location?>?, caster: Player, casterOnly: Boolean) {
        if (notes.isEmpty() || at.world == null) return
        object : BukkitRunnable() {
            var tick = 0
            var next = 0
            var where: Location = at.clone()

            override fun run() {
                if (!caster.isOnline) {
                    cancel()
                    return
                }
                follow?.get()?.let { where = it }
                while (next < notes.size && notes[next].tick <= tick) play(where, notes[next++], if (casterOnly) caster else null)
                if (next >= notes.size) cancel()
                tick++
            }
        }.runTaskTimer(plugin, 0, 1)
    }

    // ── display ──

    /**
     * What a display shows and how (2026-11-03: all of Minecraft's display settings). `item` (+ `model`,
     * `itemTransform`) / `block` (with states) / `text` by `kind`; text already filled in.
     * `stretch` multiplies `scale` per axis; `tilt` is degrees around x, y, z; `offset` the
     * translation; `brightness` packed, or -1 for the world's light; colours are #RRGGBB or "".
     */
    @JvmRecord
    data class DisplayLook(
        val kind: String, val item: String, val model: String, val itemTransform: String, val block: String, val text: String,
        val textStyle: TextStyle, val scale: Double, val stretch: Vec3, val tilt: Vec3, val offset: Vec3, val up: Double, val spin: Double,
        val spinAxis: Char, val billboard: String, val grow: String, val glow: Boolean, val glowColor: String, val brightness: Int,
        val viewRange: Float, val shadowRadius: Float, val shadowStrength: Float, val seconds: Double,
    )

    /** A text display's look: line width (pixels), background ARGB, text opacity, style flags. */
    @JvmRecord
    data class TextStyle(val lineWidth: Int, val background: Int, val opacity: Int, val flags: Byte) {
        companion object {
            @JvmField
            val PLAIN = TextStyle(200, 0x40000000, 255, 0.toByte())
        }
    }

    /**
     * A display entity sent to the players within 64 blocks of `at` for its seconds,
     * spinning / growing as set; `follow` (null: stays) gives where to keep it each step,
     * and which way it turns (its yaw).
     */
    fun display(at: Location, look: DisplayLook, follow: Supplier<Location?>?) {
        val w = at.world ?: return
        val content = content(look) ?: return
        val type = when (look.kind) {
            "block" -> EntityTypes.BLOCK_DISPLAY
            "text" -> EntityTypes.TEXT_DISPLAY
            else -> EntityTypes.ITEM_DISPLAY
        }
        val viewers = ArrayList<User>()
        for (p in w.players) {
            if (p.location.distanceSquared(at) > DISPLAY_VIEW * DISPLAY_VIEW) continue
            user(p)?.let { viewers.add(it) }
        }
        if (viewers.isEmpty()) return
        @Suppress("DEPRECATION") // nextEntityId: a free id for an entity that only exists as packets
        val id = Bukkit.getUnsafe().nextEntityId()
        val start = at.clone().add(0.0, look.up, 0.0)
        val first = ArrayList<EntityData<*>>()
        if (look.glow && "text" != look.kind) first.add(EntityData(META_FLAGS, EntityDataTypes.BYTE, FLAG_GLOWING))
        if (look.glow && rgb(look.glowColor) >= 0) first.add(EntityData(META_GLOW_COLOR, EntityDataTypes.INT, rgb(look.glowColor)))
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
        for (u in viewers) {
            send(u, WrapperPlayServerSpawnEntity(id, Optional.of(UUID.randomUUID()), type,
                Vector3d(start.x, start.y, start.z), 0f, if (follow == null) 0f else start.yaw, 0f, 0, Optional.empty()))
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

    private fun content(look: DisplayLook): Any? =
        try {
            when (look.kind) {
                "block" -> SpellFx.blockData(look.block)?.let { SpigotConversionUtil.fromBukkitBlockData(it).globalId }
                "text" -> ColorText.component(look.text)
                else -> litter.modelled(look.item, look.model)?.let { SpigotConversionUtil.fromBukkitItemStack(it) }
            }
        } catch (e: RuntimeException) {
            plugin.logger.warning("[Magic] display can't be shown: " + e.message)
            null
        }

    // ── wear ──

    /**
     * Wear: `item` shown in `slot` of `e` to the players within 64 blocks
     * (the wearer too when `selfView`) for `seconds`, sent again every half second
     * so newcomers and real equipment changes don't drop it; then everyone who saw it gets
     * the real equipment again. Ends early when the entity dies or leaves.
     */
    fun wear(e: LivingEntity, slot: String, item: ItemStack, seconds: Double, selfView: Boolean) {
        val key = e.uniqueId.toString() + ":" + slot
        worn.remove(key)?.cancel()
        val packetSlot = packetSlot(slot)
        val realSlot = realSlot(slot)
        val shown = SpigotConversionUtil.fromBukkitItemStack(item)
        val life = maxOf(1L, Math.round(seconds * 20)).toInt()
        val sawIt = HashSet<UUID>()
        val task = object : BukkitRunnable() {
            var age = 0

            override fun run() {
                val over = age >= life || !e.isValid || e.isDead
                age += WEAR_STEP.toInt()
                if (over) {
                    cancel()
                    val mine = worn[key]
                    if (mine != null && mine.taskId == taskId) worn.remove(key)
                    val real = e.equipment?.let { SpigotConversionUtil.fromBukkitItemStack(it.getItem(realSlot)) }
                    for (id in sawIt) {
                        val p = plugin.server.getPlayer(id)
                        val u = if (p == null) null else user(p)
                        if (u != null && real != null) send(u, WrapperPlayServerEntityEquipment(e.entityId, listOf(Equipment(packetSlot, real))))
                        if (p === e) p.updateInventory() // its own armour slots come back too
                    }
                    return
                }
                for (p in e.world.players) {
                    if (if (p === e) !selfView else p.location.distanceSquared(e.location) > DISPLAY_VIEW * DISPLAY_VIEW) continue
                    val u = user(p) ?: continue
                    send(u, WrapperPlayServerEntityEquipment(e.entityId, listOf(Equipment(packetSlot, shown))))
                    sawIt.add(p.uniqueId)
                }
            }
        }.runTaskTimer(plugin, 0L, WEAR_STEP)
        worn[key] = task
    }

    // ── fake blocks ──

    /**
     * Shows `data` on the given blocks (air ones only) to the players within 48
     * blocks, and the real blocks again after `seconds`. A viewer who logs out or
     * changes world gets the real chunks anyway.
     *
     * @return how many blocks were shown
     */
    fun fakeBlocks(at: Location, data: BlockData, cells: List<IntArray>, seconds: Double): Int {
        val w = at.world ?: return 0
        val base = at.block
        val fakes = ArrayList<BlockState>()
        val blocks = ArrayList<Block>()
        for (c in cells) {
            val b = base.getRelative(c[0], c[1], c[2])
            if (!b.type.isAir) continue
            val s = b.state
            s.blockData = data
            fakes.add(s)
            blocks.add(b)
        }
        if (fakes.isEmpty()) return 0
        val viewers = ArrayList<Player>()
        for (p in w.players) {
            if (p.location.distanceSquared(at) <= FAKE_VIEW * FAKE_VIEW) {
                p.sendBlockChanges(fakes)
                viewers.add(p)
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, Runnable {
            val real = blocks.map { it.state }
            for (p in viewers) {
                if (p.isOnline && p.world === w) p.sendBlockChanges(real)
            }
        }, maxOf(1L, Math.round(seconds * 20)))
        return fakes.size
    }

    private fun send(u: User, packet: PacketWrapper<*>) {
        try {
            u.sendPacket(packet)
        } catch (e: RuntimeException) {
            plugin.logger.warning("[Magic] a display packet could not be sent: $e")
        }
    }

    companion object {
        private const val DISPLAY_VIEW = 64.0
        private const val FAKE_VIEW = 48.0
        private const val STEP = 2
        private const val WEAR_STEP = 10L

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

        private fun play(at: Location, n: Song.Note, only: Player?) {
            val key = SpellFx.key(n.sound) ?: return
            val world = at.world ?: return
            if (only != null) only.playSound(at, key.toString(), SoundCategory.RECORDS, n.volume, n.pitch)
            else world.playSound(at, key.toString(), SoundCategory.RECORDS, n.volume, n.pitch)
        }

        /** The style flags byte of a text display. */
        @JvmStatic
        fun textFlags(shadow: Boolean, seeThrough: Boolean, defaultBackground: Boolean, align: String): Byte {
            var f = (if (shadow) TEXT_SHADOW else 0) or (if (seeThrough) TEXT_SEE_THROUGH else 0) or (if (defaultBackground) TEXT_DEFAULT_BACKGROUND else 0)
            if ("left" == align) f = f or TEXT_ALIGN_LEFT
            else if ("right" == align) f = f or TEXT_ALIGN_RIGHT
            return f.toByte()
        }

        /** A text background as ARGB: `hex` ("": black, Minecraft's default) at `opacity` 0–255. */
        @JvmStatic
        fun background(hex: String, opacity: Int): Int {
            val rgb = maxOf(0, rgb(hex))
            return (maxOf(0, minOf(255, opacity)) shl 24) or rgb
        }

        /** Fixed light (0–15 each) packed for the client, or -1: lit by the world. */
        @JvmStatic
        fun brightness(mode: String, block: Int, sky: Int): Int =
            if ("fixed" == mode) DisplayRules.packBrightness(maxOf(0, minOf(15, block)), maxOf(0, minOf(15, sky))) else -1

        /** The display's rotation at `t` seconds: its tilt, then its spin around the chosen axis. */
        @JvmStatic
        fun rotation(look: DisplayLook, t: Double): DisplayRules.Quat {
            val tilt = DisplayRules.fromDegrees(look.tilt)
            return if (look.spin == 0.0) tilt else DisplayRules.multiply(DisplayRules.turn(look.spinAxis, look.spin * t), tilt)
        }

        /** Scale (stretched per axis) and rotation (tilt, then spin) at `t` seconds, `life` (0–1) through, eased by the client over one step. */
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

        private fun packetSlot(slot: String): EquipmentSlot = when (slot) {
            "chest" -> EquipmentSlot.CHEST_PLATE
            "legs" -> EquipmentSlot.LEGGINGS
            "feet" -> EquipmentSlot.BOOTS
            "mainhand" -> EquipmentSlot.MAIN_HAND
            "offhand" -> EquipmentSlot.OFF_HAND
            else -> EquipmentSlot.HELMET
        }

        private fun realSlot(slot: String): BukkitSlot = when (slot) {
            "chest" -> BukkitSlot.CHEST
            "legs" -> BukkitSlot.LEGS
            "feet" -> BukkitSlot.FEET
            "mainhand" -> BukkitSlot.HAND
            "offhand" -> BukkitSlot.OFF_HAND
            else -> BukkitSlot.HEAD
        }

        /** The scale factor of a growing display, `life` 0–1 through its time. */
        @JvmStatic
        fun growScale(grow: String, life: Double): Double = when (grow) {
            "out" -> life
            "in" -> 1 - life
            else -> 1.0
        }

        /** The billboard byte of a display: fixed 0, vertical 1, horizontal 2, center 3. */
        @JvmStatic
        fun billboard(mode: String): Byte = DisplayRules.billboard(mode)

        /** #RRGGBB as a number; -1 for anything else ("" is none). */
        @JvmStatic
        fun rgb(hex: String): Int = if (WandRules.isColor(hex)) WandRules.rgb(hex) else -1

        private fun user(p: Player): User? = PacketEvents.getAPI()?.playerManager?.getUser(p)
    }
}
