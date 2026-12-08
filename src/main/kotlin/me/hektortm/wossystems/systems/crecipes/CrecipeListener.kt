package me.hektortm.wossystems.systems.crecipes

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.crecipes.model.Crecipe
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.block.Crafter
import org.bukkit.block.Furnace
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockCookEvent
import org.bukkit.event.block.CrafterCraftEvent
import org.bukkit.event.inventory.FurnaceBurnEvent
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.inventory.PrepareItemCraftEvent
import org.bukkit.event.inventory.PrepareSmithingEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.inventory.CraftingInventory
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.SmithingInventory
import org.bukkit.plugin.java.JavaPlugin

/**
 * Custom recipes in the crafting grid, the crafter, the smithing table and
 * the cooking blocks.
 *
 * Crafting and smithing: on every change of the grid the result is set to
 * what the matching custom recipe gives, or to nothing when the player's
 * conditions fail. A vanilla recipe with a custom item in it gives nothing.
 * When the server itself knows no recipe for the grid (a custom item whose
 * name or lore was filled in for its owner no longer equals its definition),
 * the click on the result is carried out here, one craft per click.
 *
 * Cooking: the server matches on its own; a custom item is only let through
 * when a custom cooking recipe for that block lists it.
 */
class CrecipeListener(private val recipes: CrecipeManager) : Listener {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        recipes.refreshBook(event.player)
    }

    // ── crafting ───────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    fun onPrepareCraft(event: PrepareItemCraftEvent) {
        val player = event.view.player as? Player ?: return
        showCraftingResult(player, event.inventory, true)
    }

    /** Puts into the result slot what the grid gives this player (see the class comment). */
    private fun showCraftingResult(player: Player, inventory: CraftingInventory, debug: Boolean) {
        val matrix = inventory.matrix
        val match = recipes.matchCrafting(matrix)
        if (match == null) {
            if (recipes.holdsCitem(*matrix) || recipes.isOurs(inventory.recipe)) inventory.result = null
            return
        }
        val allowed = recipes.allowed(player, match)
        if (debug) recipes.debug(player, match, allowed)
        inventory.result = if (allowed) recipes.result(match, player, null) else null
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onResultClick(event: InventoryClickEvent) {
        if (event.slotType != InventoryType.SlotType.RESULT) return
        val player = event.whoClicked as? Player ?: return
        when (val inventory = event.inventory) {
            is CraftingInventory -> craftingClick(event, player, inventory)
            is SmithingInventory -> smithingClick(event, player, inventory)
        }
    }

    private fun craftingClick(event: InventoryClickEvent, player: Player, inventory: CraftingInventory) {
        val match = recipes.matchCrafting(inventory.matrix) ?: return
        if (!recipes.allowed(player, match)) {
            event.isCancelled = true
            return
        }
        val result = recipes.result(match, player, null)
        if (result == null) {
            event.isCancelled = true
        } else if (inventory.recipe == null) {
            event.isCancelled = true
            val toInventory = event.isShiftClick
            later { craftByHand(player, inventory, match, toInventory) }
        } else {
            countAfterClick(event, player, match, result)
        }
    }

    /**
     * A craft the server carries out itself: once the click is through, the
     * number of items it made goes to quests and the commands.
     */
    private fun countAfterClick(event: InventoryClickEvent, player: Player, match: Crecipe, result: ItemStack) {
        val before = recipes.carried(player, result)
        val dropped = event.action == InventoryAction.DROP_ONE_SLOT || event.action == InventoryAction.DROP_ALL_SLOT
        later { recipes.crafted(player, match, CrecipeRules.crafted(before, recipes.carried(player, result), dropped, result.amount)) }
    }

    /** One craft of a grid the server has no recipe for: an item off every slot, the result to the cursor or the inventory. */
    private fun craftByHand(player: Player, inventory: CraftingInventory, expected: Crecipe, toInventory: Boolean) {
        if (!player.isOnline || player.openInventory.topInventory !== inventory) return
        val matrix = inventory.matrix
        val match = recipes.matchCrafting(matrix)
        if (match !== expected || !recipes.allowed(player, match)) return
        val result = recipes.result(match, player, null)
        if (result == null || !hand(player, result, toInventory)) return
        inventory.matrix = oneLess(matrix)
        showCraftingResult(player, inventory, false)
        player.updateInventory()
        recipes.crafted(player, match, result.amount)
    }

    // ── smithing ───────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    fun onPrepareSmithing(event: PrepareSmithingEvent) {
        val player = event.view.player as? Player ?: return
        val inventory = event.inventory
        val inputs = inputs(inventory)
        val match = recipes.matchSmithing(inputs[0], inputs[1], inputs[2])
        if (match == null) {
            if (recipes.holdsCitem(*inputs) || recipes.isOurs(inventory.recipe)) event.result = null
            return
        }
        val allowed = recipes.allowed(player, match)
        recipes.debug(player, match, allowed)
        event.result = if (allowed) recipes.result(match, player, inputs[1]) else null
    }

    private fun smithingClick(event: InventoryClickEvent, player: Player, inventory: SmithingInventory) {
        val inputs = inputs(inventory)
        val match = recipes.matchSmithing(inputs[0], inputs[1], inputs[2]) ?: return
        val result = if (recipes.allowed(player, match)) recipes.result(match, player, inputs[1]) else null
        if (result == null) {
            event.isCancelled = true
        } else if (inventory.recipe == null) {
            event.isCancelled = true
            val toInventory = event.isShiftClick
            later { smithByHand(player, inventory, match, toInventory) }
        } else {
            countAfterClick(event, player, match, result)
        }
    }

    private fun smithByHand(player: Player, inventory: SmithingInventory, expected: Crecipe, toInventory: Boolean) {
        if (!player.isOnline || player.openInventory.topInventory !== inventory) return
        val inputs = inputs(inventory)
        val match = recipes.matchSmithing(inputs[0], inputs[1], inputs[2])
        if (match !== expected || !recipes.allowed(player, match)) return
        val result = recipes.result(match, player, inputs[1])
        if (result == null || !hand(player, result, toInventory)) return
        val left = oneLess(inputs)
        inventory.inputTemplate = left[0]
        inventory.inputEquipment = left[1]
        inventory.inputMineral = left[2]
        // What is left decides the next result; nothing left, nothing shown.
        val next = recipes.matchSmithing(left[0], left[1], left[2])
        inventory.result = if (next != null && recipes.allowed(player, next)) recipes.result(next, player, left[1]) else null
        player.updateInventory()
        recipes.crafted(player, match, result.amount)
    }

    // ── shared ─────────────────────────────────────────────────────────────────

    private fun later(task: () -> Unit) {
        Bukkit.getScheduler().runTask(plugin, Runnable { task() })
    }

    // ── the crafter block ──────────────────────────────────────────────────────

    /** Nobody stands at a crafter, so a recipe with conditions never works there. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onCrafter(event: CrafterCraftEvent) {
        val crafter = event.block.getState(false) as? Crafter ?: return
        val matrix: Array<ItemStack?> = crafter.inventory.contents
        val match = recipes.matchCrafting(matrix)
        if (match == null) {
            if (recipes.holdsCitem(*matrix) || recipes.isOurs(event.recipe)) event.isCancelled = true
            return
        }
        val result = if (recipes.hasConditions(match)) null else recipes.result(match, null, null)
        if (result == null) event.isCancelled = true else event.result = result
    }

    // ── cooking ────────────────────────────────────────────────────────────────

    /** A furnace does not light for a custom item it may not cook. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBurn(event: FurnaceBurnEvent) {
        val furnace = event.block.getState(false) as? Furnace ?: return
        if (!mayCook(furnace.inventory.smelting, event.block)) event.isCancelled = true
    }

    /** A furnace that is already lit, and a campfire, cook nothing out of a custom item they may not cook. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onCook(event: BlockCookEvent) {
        if (!mayCook(event.source, event.block)) event.isCancelled = true
    }

    /** A custom item that may not be cooked on a campfire is not put on one. */
    @EventHandler(priority = EventPriority.HIGH)
    fun onCampfire(event: PlayerInteractEvent) {
        val block = event.clickedBlock
        if (event.action != Action.RIGHT_CLICK_BLOCK || block == null || "campfire" != station(block.type)) return
        if (!mayCook(event.item, block)) event.setUseInteractedBlock(Event.Result.DENY)
    }

    private fun mayCook(item: ItemStack?, block: Block): Boolean {
        val citem = if (item == null) null else CitemManager.citemIdOf(item)
        val station = station(block.type)
        return citem == null || station == null || recipes.mayCook(citem, station)
    }

    private companion object {
        fun inputs(inventory: SmithingInventory): Array<ItemStack?> =
            arrayOf(inventory.inputTemplate, inventory.inputEquipment, inventory.inputMineral)

        /** The items with one taken off every stack. */
        fun oneLess(items: Array<ItemStack?>): Array<ItemStack?> =
            Array(items.size) { i ->
                val item = items[i]
                if (item == null || item.type.isAir || item.amount <= 1) {
                    null
                } else {
                    item.clone().also { it.amount = item.amount - 1 }
                }
            }

        /**
         * Gives the result to the player: onto the cursor (if it is empty or holds
         * the same item with room left) or, for a shift-click, into the inventory.
         * False, and nothing given, when there is no room.
         */
        fun hand(player: Player, result: ItemStack, toInventory: Boolean): Boolean {
            if (toInventory) {
                if (room(player, result) < result.amount) return false
                player.inventory.addItem(result.clone())
                return true
            }
            val cursor = player.itemOnCursor
            if (cursor.type.isAir) {
                player.setItemOnCursor(result.clone())
                return true
            }
            if (!cursor.isSimilar(result) || cursor.amount + result.amount > cursor.maxStackSize) return false
            cursor.amount = cursor.amount + result.amount
            player.setItemOnCursor(cursor)
            return true
        }

        /** How many of the item still fit into the player's inventory. */
        fun room(player: Player, item: ItemStack): Int =
            player.inventory.storageContents.sumOf { slot ->
                when {
                    slot == null || slot.type.isAir -> item.maxStackSize
                    slot.isSimilar(item) -> maxOf(0, slot.maxStackSize - slot.amount)
                    else -> 0
                }
            }

        /** The station name a cooking recipe uses for a block, or null for any other block. */
        fun station(block: Material): String? =
            when (block) {
                Material.FURNACE -> "furnace"
                Material.BLAST_FURNACE -> "blast_furnace"
                Material.SMOKER -> "smoker"
                Material.CAMPFIRE, Material.SOUL_CAMPFIRE -> "campfire"
                else -> null
            }
    }
}
