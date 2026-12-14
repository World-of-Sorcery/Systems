package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.crecipes.CrecipeRules
import me.hektortm.wossystems.systems.fishing.model.FishingItem
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import me.hektortm.wosCore.Utils
import org.bukkit.enchantments.Enchantment
import org.bukkit.entity.Item
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerFishEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import java.util.logging.Level
import kotlin.random.Random

/**
 * A cast (spec "A cast"): on a caught fish the pool is built from the player's regions, fishing level, conditions and
 * rod luck, one catch is picked by weight and replaces the vanilla item; [FishingCast] does the rest.
 */
class FishingListener(private val hub: DAOHub) : Listener {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val cast = FishingCast(plugin, hub)
    private val debug = FishingDebug(plugin, hub)

    @EventHandler(ignoreCancelled = true)
    fun onFish(event: PlayerFishEvent) {
        if (event.state != PlayerFishEvent.State.CAUGHT_FISH) return
        val entity = event.caught as? Item ?: return
        val player = event.player
        var stage = "start"
        try {
            handle(event, entity, player) { stage = it }
        } catch (e: Exception) {
            plugin.logger.log(Level.SEVERE, "[Fishing] ${player.name}: the cast failed at '$stage'", e)
        }
    }

    private fun handle(event: PlayerFishEvent, entity: Item, player: Player, stage: (String) -> Unit) {
        stage("settings")
        val settings = hub.fishingDAO.settings()
        val regions = plugin.playerRegions[player.uniqueId] ?: emptyList()

        stage("rod luck and level")
        val rod = event.hand?.let { player.inventory.getItem(it) }
        val rodValue = rod?.let { plugin.citemManager.valueOf(it, settings.luckKey) }
        val luck = FishingRules.luck(rodValue, rod?.getEnchantmentLevel(Enchantment.LUCK_OF_THE_SEA) ?: 0)
        val level = if (settings.levelsOn) FishingRules.level(hub.statsDAO.getPlayerStatValue(player.uniqueId, settings.xpStat), settings.levels) else 0

        stage("pool")
        val pool = FishingRules.pool(
            hub.fishingDAO.all(), regions, level, settings.levelsOn,
            { hub.citemDAO.citemExists(it) }, { conditionsMet(player, it) }, luck,
        )
        stage("pick and item")
        val picked = FishingRules.pick(pool, Random.nextDouble())
        val stack = picked?.let { build(it, player) }

        // Debug lines never change the catch: a failing condition check here must not abort the cast.
        if (plugin.debugMode.isOn(player)) {
            try {
                debug.show(player, pool, picked, regions, level, luck)
            } catch (e: Exception) {
                plugin.logger.log(Level.WARNING, "[Fishing] ${player.name}: the debug view failed", e)
            }
        }

        stage("give the item")
        if (picked == null || stack == null) {
            if (FishingRules.emptyAction(settings.nothing) == FishingRules.EmptyAction.VANILLA) return
            if (!settings.vanillaXp) event.expToDrop = 0
            entity.remove()
            Utils.success(player, FishingCast.LANG, "nothing")
            return
        }

        if (!settings.vanillaXp) event.expToDrop = 0
        entity.itemStack = stack.first
        stage("after the catch")
        val name = try {
            itemName(stack.first)
        } catch (e: Exception) {
            picked.citem
        }
        cast.finish(player, picked, name, stack.first.amount, stack.second, regions)
    }

    /** The catch's conditions, combined by its match type; a catch without conditions always passes. */
    private fun conditionsMet(player: Player, item: FishingItem): Boolean {
        val conditions = hub.fishingDAO.conditions(item.id ?: return true)
        val met = conditions.count { plugin.conditionHandler.evaluate(player, it, null) }
        return CrecipeRules.allowed(item.matchtype, conditions.size, met)
    }

    /** The item to give (personalised, amount and size rolled) and the size; null when the custom item is gone. */
    private fun build(catch: FishingItem, player: Player): Pair<ItemStack, Double?>? {
        val base = hub.citemDAO.getCitem(catch.citem) ?: return null
        val stack = plugin.citemManager.personalize(base, player)
        stack.amount = minOf(FishingRules.rollAmount(catch, Random), stack.maxStackSize).coerceAtLeast(1)
        val size = FishingRules.rollSize(catch, Random)
        if (size != null) FishSize.set(stack, size)
        return stack to size
    }

    /** The item's name as plain text (its custom name, else its material in words). */
    private fun itemName(stack: ItemStack): String {
        val meta = stack.itemMeta
        val custom = meta?.displayName()
        if (meta != null && meta.hasDisplayName() && custom != null) return PlainTextComponentSerializer.plainText().serialize(custom)
        return stack.type.name.lowercase().split('_').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    }
}
