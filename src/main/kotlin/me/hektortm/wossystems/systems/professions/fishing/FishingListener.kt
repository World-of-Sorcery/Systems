package me.hektortm.wossystems.systems.professions.fishing

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.InteractionManager
import me.hektortm.wossystems.systems.quests.QuestHooks
import org.bukkit.Material
import org.bukkit.entity.Item
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerFishEvent
import org.bukkit.inventory.ItemStack
import java.util.concurrent.ThreadLocalRandom
import org.bukkit.plugin.java.JavaPlugin

class FishingListener(private val hub: DAOHub) : Listener {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val interactionManager: InteractionManager = plugin.interactionManager

    @EventHandler
    fun onFish(event: PlayerFishEvent) {
        if (event.state != PlayerFishEvent.State.CAUGHT_FISH) return
        val player = event.player
        val region = plugin.playerRegion(player.uniqueId)
        val rarity = getRandomRarity()
        event.expToDrop = 0
        try {
            val fishingItem = hub.fishingDAO.getRandomItemByRarityAndRegion(rarity, region)
            if (fishingItem == null) {
                fallback(player, event)
                return
            }
            val caughtItemEntity = event.caught as Item
            val id = fishingItem.citem
            if (!hub.citemDAO.citemExists(id)) {
                fallback(player, event)
                return
            }
            val citem = plugin.citemManager.personalize(hub.citemDAO.getCitem(id), player)
            if (citem == null) {
                fallback(player, event)
                return
            }
            caughtItemEntity.itemStack = citem
            QuestHooks.report(player, "fishing", "caught", mapOf("fish" to fishingItem.id))
            interactionManager.triggerInteraction(fishingItem.interaction, player, null)
        } catch (e: Exception) {
            plugin.logger.severe("[" + player.name + "] Error while fishing: " + e.message)
        }
    }

    private fun fallback(p: Player, e: PlayerFishEvent) {
        val caughtItemEntity = e.caught as Item
        caughtItemEntity.itemStack = ItemStack(Material.AIR)
        p.sendMessage("§7Your line broke...")
    }

    private fun getRandomRarity(): String {
        val chance = ThreadLocalRandom.current().nextFloat(100f)
        return when {
            chance < 50 -> "COMMON" // 50% chance (0-49.999...)
            chance < 80 -> "UNCOMMON" // 30% chance (50-79.999...)
            chance < 95 -> "RARE" // 15% chance (80-94.999...)
            chance < 99 -> "EPIC" // 4% chance (95-98.999...)
            chance < 99.7 -> "LEGENDARY" // 0.7% chance (99-99.699...)
            chance < 99.97 -> "ANCIENT" // 0.27% chance (99.7-99.969...)
            else -> "MYTHIC" // 0.03% chance (99.97-100)
        }
    }
}
