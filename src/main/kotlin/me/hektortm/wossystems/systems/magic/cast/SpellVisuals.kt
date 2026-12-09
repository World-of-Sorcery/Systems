package me.hektortm.wossystems.systems.magic.cast

import com.github.retrooper.packetevents.protocol.player.Equipment
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot
import com.github.retrooper.packetevents.protocol.player.User
import com.github.retrooper.packetevents.wrapper.PacketWrapper
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment
import io.github.retrooper.packetevents.util.SpigotConversionUtil
import me.hektortm.wossystems.systems.interactions.Packets
import me.hektortm.wossystems.systems.magic.WandRules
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
import java.util.UUID
import java.util.function.Supplier
import kotlin.random.Random
import org.bukkit.inventory.EquipmentSlot as BukkitSlot

/**
 * The looks-only effects (more-nodes spec §4.4): fireworks that never hurt, lightning
 * without damage, songs, fake blocks only the nearby players see, worn items sent as
 * equipment packets (2026-11-03 spec §2), and the display entities ([displays]). Nothing
 * here changes the world.
 */
class SpellVisuals(private val plugin: Plugin, litter: SpellLitter) : Listener {

    /** Display entities sent as packets. */
    val displays = SpellDisplays(plugin, litter)

    /** The running Wear of each entity's slot ("uuid:slot"): a newer one replaces it. */
    private val worn = HashMap<String, BukkitTask>()

    // ── firework, lightning ──

    /**
     * A firework at `at`, tagged so it hurts no one. With a `flight` duration (1–3) it flies like a rocket
     * of that duration and bursts when one would; without, it bursts at once (`height` 0) or after rising a little.
     */
    fun firework(at: Location, color: String, fade: String, style: String, flicker: Boolean, trail: Boolean, height: Double, flight: Int) {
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
            meta.power = flight.coerceIn(0, 3)
            f.fireworkMeta = meta
        }
        when {
            // A rocket's own lifetime for that flight duration (Minecraft: 10 × (1 + power) + 0–5 + 0–6 ticks).
            flight > 0 -> fw.ticksToDetonate = 10 * (1 + flight.coerceIn(1, 3)) + Random.nextInt(6) + Random.nextInt(7)
            height <= 0 -> fw.detonate()
            else -> fw.ticksToDetonate = maxOf(1L, Math.round(height * 6)).toInt()
        }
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
                        val u = if (p == null) null else Packets.user(p)
                        if (u != null && real != null) send(u, WrapperPlayServerEntityEquipment(e.entityId, listOf(Equipment(packetSlot, real))))
                        if (p === e) p.updateInventory() // its own armour slots come back too
                    }
                    return
                }
                for (p in e.world.players) {
                    if (if (p === e) !selfView else p.location.distanceSquared(e.location) > WEAR_VIEW * WEAR_VIEW) continue
                    val u = Packets.user(p) ?: continue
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
            plugin.logger.warning("[Magic] a worn item packet could not be sent: $e")
        }
    }

    companion object {
        /** Players this close see a worn item. */
        private const val WEAR_VIEW = 64.0

        /** Players this close see fake blocks. */
        private const val FAKE_VIEW = 48.0

        /** Ticks between two sends of a worn item. */
        private const val WEAR_STEP = 10L

        private fun play(at: Location, n: Song.Note, only: Player?) {
            val key = SpellFx.key(n.sound) ?: return
            val world = at.world ?: return
            if (only != null) only.playSound(at, key.toString(), SoundCategory.RECORDS, n.volume, n.pitch)
            else world.playSound(at, key.toString(), SoundCategory.RECORDS, n.volume, n.pitch)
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

        /** #RRGGBB as a number; -1 for anything else ("" is none). */
        fun rgb(hex: String): Int = if (WandRules.isColor(hex)) WandRules.rgb(hex) else -1
    }
}
