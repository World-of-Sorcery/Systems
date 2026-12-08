package me.hektortm.wossystems.systems.magic

import org.bukkit.entity.ItemFrame
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.PlayerArmorStandManipulateEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerRespawnEvent
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps wands bound (magic spec §6.1). Dropping and containers are refused by the existing
 * undroppable / unstashable listeners; here: item frames and armor stands, death (the wand
 * stays: it is taken out of the drops and given back on respawn), picking up a wand, and
 * wands that aren't the holder's own (removed at join and in the periodic check).
 */
internal class WandListener(private val plugin: Plugin, private val wands: WandService) : Listener {

    private val diedWithWand: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onFrame(e: PlayerInteractEntityEvent) {
        if (e.rightClicked is ItemFrame && wands.isWand(e.player.inventory.getItem(e.hand))) e.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onArmorStand(e: PlayerArmorStandManipulateEvent) {
        if (wands.isWand(e.playerItem)) e.isCancelled = true
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onDeath(e: PlayerDeathEvent) {
        val had = e.drops.removeIf(wands::isWand)
        if (e.keepInventory) return
        if (had) diedWithWand.add(e.entity.uniqueId)
    }

    @EventHandler
    fun onRespawn(e: PlayerRespawnEvent) {
        val p = e.player
        if (diedWithWand.remove(p.uniqueId)) plugin.server.scheduler.runTask(plugin, Runnable { wands.restore(p) })
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onPickup(e: EntityPickupItemEvent) {
        val item = e.item.itemStack
        if (!wands.isWand(item) && !wands.isUnboundWandCitem(item)) return
        val p = e.entity as? Player
        if (p != null && wands.isOwnWand(item, p)) return // restored onto the ground with a full inventory
        e.isCancelled = true
        e.item.remove() // a wand on the ground is never someone's to take
    }

    @EventHandler
    fun onJoin(e: PlayerJoinEvent) {
        val p = e.player
        plugin.server.scheduler.runTaskLater(plugin, Runnable {
            if (p.isOnline) wands.removeForeign(p)
        }, 20L)
    }
}
