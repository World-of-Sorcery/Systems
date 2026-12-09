package me.hektortm.wossystems.systems.magic.cast

import com.destroystokyo.paper.profile.ProfileProperty
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.systems.citems.CitemDAO
import me.hektortm.wossystems.systems.guis.GuiRules
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Particle
import org.bukkit.block.data.BlockData
import org.bukkit.entity.Entity
import org.bukkit.entity.FallingBlock
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.entity.ItemMergeEvent
import org.bukkit.event.inventory.InventoryPickupItemEvent
import org.bukkit.event.player.PlayerAttemptPickupItemEvent
import org.bukkit.event.world.EntitiesLoadEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import org.bukkit.persistence.PersistentDataType
import org.bukkit.util.Vector
import java.util.UUID
import java.util.concurrent.ThreadLocalRandom

/**
 * Items and falling blocks a spell drops (more-nodes spec §3.3): tagged `wos:spell_litter`
 * on the entity and the stack, never saved with the chunk, never merged, never picked up into
 * any inventory, removed when their time ends. A tagged one found when a chunk loads (left by
 * a crash) is removed. A falling block never places a block and never drops an item.
 */
class SpellLitter(private val plugin: WoSSystems, private val citems: CitemDAO) : Listener {

    /** How a "vanish" drop disappears when a player touches it. */
    private data class Vanish(val particle: String, val sound: String)

    /** Falling blocks that shatter on landing (the others vanish quietly). */
    private val shatter = HashSet<UUID>()
    private val vanish = HashMap<UUID, Vanish>()
    private val unknownItems = HashSet<String>()

    /** The stack for an item field: a vanilla id with a colon, else a custom item; null (logged once) when unknown. */
    fun stack(item: String): ItemStack? {
        var s: ItemStack? = null
        if (item.contains(":")) {
            val m = Material.matchMaterial(item)
            if (m != null && m.isItem && !m.isAir) s = ItemStack(m)
        } else {
            s = citems.getCitem(item)
        }
        if (s == null && unknownItems.add(item)) plugin.logger.warning("[Magic] unknown item '$item'")
        return s
    }

    /**
     * The stack for an item field with an optional model field (2026-11-03 spec §4): the
     * item showing that model (a bare name is `wos:`); with a model and no item, a paper
     * item carries it. `head` (request #17): a player head's texture, a link or base64 value as on
     * GUI heads; ignored on any other item. Null when neither item nor model gives anything.
     */
    fun modelled(item: String, model: String, head: String = ""): ItemStack? {
        val key = GuiRules.resourceKey(model, "wos")
        if (key == null && model.isNotBlank() && unknownItems.add("model $model")) plugin.logger.warning("[Magic] invalid model '$model'")
        val s = (if (item.isBlank()) (if (key == null) null else ItemStack(Material.PAPER)) else stack(item)) ?: return null
        if (key == null && head.isBlank()) return s
        val meta = s.itemMeta ?: return s
        if (key != null) meta.setItemModel(NamespacedKey(key.namespace, key.path))
        if (head.isNotBlank() && meta is SkullMeta) {
            val profile = Bukkit.createProfile(UUID.randomUUID())
            profile.setProperty(ProfileProperty("textures", GuiRules.skinTexture(head)))
            meta.playerProfile = profile
        }
        s.itemMeta = meta
        return s
    }

    fun dropItems(
        at: Location, item: String, amount: Int, spread: Double, lift: Double, seconds: Int, vanishes: Boolean,
        particle: String, sound: String, glow: Boolean,
    ) {
        val w = at.world ?: return
        val base = stack(item) ?: return
        for (i in 0 until amount) {
            val one = base.clone()
            one.amount = 1
            val meta = one.itemMeta
            if (meta != null) { // a random id per stack, so two drops never stack
                meta.persistentDataContainer.set(KEY, PersistentDataType.STRING, UUID.randomUUID().toString())
                one.itemMeta = meta
            }
            val e = w.dropItem(at, one) { d ->
                d.persistentDataContainer.set(KEY, PersistentDataType.BYTE, 1.toByte())
                d.isPersistent = false
                d.setCanMobPickup(false)
                d.isUnlimitedLifetime = false
                d.isGlowing = glow
                d.velocity = scatter(spread, lift)
            }
            if (vanishes) vanish[e.uniqueId] = Vanish(particle, sound)
            removeLater(e, seconds)
        }
    }

    fun fallingBlocks(at: Location, data: BlockData, amount: Int, spread: Double, lift: Double, shatters: Boolean, seconds: Int) {
        val w = at.world ?: return
        for (i in 0 until amount) {
            val fb = w.spawn(at, FallingBlock::class.java) { f ->
                f.blockData = data
                f.persistentDataContainer.set(KEY, PersistentDataType.BYTE, 1.toByte())
                f.isPersistent = false
                f.dropItem = false
                f.setCancelDrop(true)
                f.setHurtEntities(false)
                f.velocity = scatter(spread, lift)
            }
            if (shatters) shatter.add(fb.uniqueId)
            removeLater(fb, seconds)
        }
    }

    private fun removeLater(e: Entity, seconds: Int) {
        Bukkit.getScheduler().runTaskLater(plugin, Runnable { forget(e) }, maxOf(1, seconds) * 20L)
    }

    private fun forget(e: Entity) {
        vanish.remove(e.uniqueId)
        shatter.remove(e.uniqueId)
        e.remove()
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPlayerPickup(e: PlayerAttemptPickupItemEvent) {
        val item = e.item
        if (!tagged(item)) return
        e.isCancelled = true
        val v = vanish[item.uniqueId] ?: return // pickup: none
        val at = item.location.add(0.0, 0.2, 0.0)
        SpellFx.particle(at, v.particle, "#FFFFFF", 4, 0.1)
        SpellFx.sound(at, v.sound, 0.6f, 1.2f)
        forget(item)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onEntityPickup(e: EntityPickupItemEvent) {
        if (tagged(e.item)) e.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onHopperPickup(e: InventoryPickupItemEvent) {
        if (!tagged(e.item)) return
        e.isCancelled = true
        forget(e.item) // a hopper would try every tick
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onMerge(e: ItemMergeEvent) {
        if (tagged(e.entity) || tagged(e.target)) e.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onLand(e: EntityChangeBlockEvent) {
        val fb = e.entity as? FallingBlock ?: return
        if (!tagged(fb)) return
        e.isCancelled = true
        if (shatter.contains(fb.uniqueId)) {
            val data = fb.blockData
            val at = fb.location
            val world = at.world
            if (world != null) {
                world.spawnParticle(Particle.BLOCK, at, 20, 0.3, 0.3, 0.3, data)
                world.playSound(at, data.soundGroup.breakSound, 0.8f, 1f)
            }
        }
        forget(fb)
    }

    /** Litter left by a crash: not persistent, but removed here in case a chunk saved it anyway. */
    @EventHandler
    fun onEntitiesLoad(e: EntitiesLoadEvent) {
        for (entity in e.entities) {
            if (tagged(entity)) entity.remove()
        }
    }

    companion object {
        val KEY = NamespacedKey("wos", "spell_litter")

        fun tagged(e: Entity): Boolean = e.persistentDataContainer.has(KEY, PersistentDataType.BYTE)

        private fun scatter(spread: Double, lift: Double): Vector {
            val r = ThreadLocalRandom.current()
            return Vector(r.nextDouble(-spread, spread), lift * r.nextDouble(0.6, 1.0), r.nextDouble(-spread, spread))
        }
    }
}
