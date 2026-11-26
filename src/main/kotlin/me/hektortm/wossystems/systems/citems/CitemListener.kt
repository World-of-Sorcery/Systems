package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonParser
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.WoSCore
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.InteractionManager
import me.hektortm.wossystems.systems.interactions.InterListener.buildKey
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.data.Waterlogged
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerItemConsumeEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataContainer
import org.bukkit.persistence.PersistentDataType
import java.util.UUID

class CitemListener(private val hub: DAOHub) : Listener {
    private val plugin: WoSSystems = WoSSystems.getPlugin(WoSSystems::class.java)
    private val citemManager: CitemManager = plugin.citemManager
    private val interactionManager: InteractionManager = plugin.interactionManager
    private val citemDisplays: CitemDisplays = plugin.citemDisplays
    private val displayCooldowns = HashMap<UUID, Long>()

    @EventHandler
    fun onPlayerInteract(e: PlayerInteractEvent) {
        val p = e.player
        val action = e.action
        val item = e.item

        val locClicked = getClickedLocation(e)

        if (locClicked != null &&
            isEmptyHandInteraction(e, p) &&
            isDisplayBlock(e.clickedBlock)
        ) {
            handleDisplayInteraction(e, p, action, locClicked)
            return
        }

        if (citemManager.isCitem(item)) {
            handleCitemPlacement(e, p, item!!, action)
            handleCitemActions(e, p, action, item)
        }
    }

    /** An unusable item is not used on a mob or another entity either (name tag, shears, lead …). */
    @EventHandler
    fun onUseOnEntity(e: PlayerInteractEntityEvent) {
        if (isUnusable(e.player.inventory.getItem(e.hand))) e.isCancelled = true
    }

    // Whatever gets past the click (a client that places or eats anyway) is stopped here.
    @EventHandler
    fun onPlaceUnusable(e: BlockPlaceEvent) {
        if (isUnusable(e.itemInHand) || isUnplaceable(e.itemInHand)) {
            e.isCancelled = true
        } else if (citemManager.isCitem(e.itemInHand) && CitemRules.placeRefused(WoSCore.identity())) {
            // Live refuses every placed custom item (network rule); staging, backend, hub and the unconfigured legacy server allow it
            e.isCancelled = true
            Utils.error(e.player, "citems", "no-place-live")
        }
    }

    @EventHandler
    fun onConsumeUnusable(e: PlayerItemConsumeEvent) {
        if (isUnusable(e.item)) e.isCancelled = true
    }

    private fun getClickedLocation(e: PlayerInteractEvent): Location? = e.clickedBlock?.location

    @Suppress("UNUSED_PARAMETER") // e: as before
    private fun isEmptyHandInteraction(e: PlayerInteractEvent, p: Player): Boolean =
        p.inventory.itemInMainHand.type.isAir

    private fun isDisplayBlock(block: Block?): Boolean {
        if (block == null) return false
        return block.type == Material.BARRIER || block.type == Material.DEAD_TUBE_CORAL_FAN
    }

    private fun handleDisplayInteraction(e: PlayerInteractEvent, p: Player, action: Action, loc: Location) {
        if (!hub.citemDAO.isItemDisplay(loc)) return

        if (action.isRightClick && !p.isSneaking) handleRightClickDisplay(e, p, loc)
        if (action.isRightClick && p.isSneaking) handleSneakRightClickDisplay(e, p, loc)
    }

    @Suppress("UNUSED_PARAMETER") // e: as before
    private fun handleRightClickDisplay(e: PlayerInteractEvent, p: Player, loc: Location) {
        // One cooldown for the whole click: the event fires once per hand
        if (isOnCooldown(p)) return
        updateCooldown(p)

        triggerInteractionForDisplay(p, loc)
    }

    /** Runs the placed item's "placed" interaction, if it has one. */
    private fun triggerInteractionForDisplay(p: Player, loc: Location) {
        val id = hub.citemDAO.getItemDisplayID(loc)
        val citem = if (id == null) null else hub.citemDAO.getCitem(id)
        if (citem == null || !citem.hasItemMeta()) return

        val data = citem.itemMeta.persistentDataContainer
        val interId = data.get(Keys.PLACED_ACTION.get(), PersistentDataType.STRING) ?: return

        // A quest or sequence waiting on this click takes it (a stove on a plot), or the recipe menu opens.
        if (plugin.questEngine != null && plugin.questEngine.clicks().click(p, interId, buildKey(loc))) return
        // Like a bound block: an interaction with a touch display runs through that display, not by clicking.
        val inter = hub.interactionDAO.getInteractionByID(interId)
        if (inter != null && inter.isTouchOnly) return

        plugin.interactionManager.triggerInteraction(interId, p, buildKey(loc))
    }

    private fun handleSneakRightClickDisplay(e: PlayerInteractEvent, p: Player, loc: Location) {
        if (!hub.citemDAO.isItemDisplay(loc)) return
        if (hub.citemDAO.isCreativePlaced(loc) && p.gameMode != GameMode.CREATIVE) return

        if (!hub.citemDAO.isItemDisplayOwner(loc, p.uniqueId) &&
            p.gameMode != GameMode.CREATIVE
        ) {
            p.sendMessage("You are not the owner of this display.")
            return
        }

        if (isOnCooldown(p)) return
        updateCooldown(p)

        val id = hub.citemDAO.getItemDisplayID(loc)
        val give = hub.citemDAO.getCitem(id)!!
        give.amount = 1

        citemDisplays.removeEntityAtLocation(hub.citemDAO.getDisplayLocation(loc)!!)

        if (p.gameMode == GameMode.CREATIVE) {
            hub.citemDAO.removeItemDisplay(hub.citemDAO.getUUID(loc), loc)
        } else {
            hub.citemDAO.removeItemDisplay(p.uniqueId, loc)
        }

        e.clickedBlock!!.type = Material.AIR
        citemDisplays.spawnPickupParticle(loc)
        p.playSound(loc, Sound.BLOCK_CHISELED_BOOKSHELF_PICKUP, 1f, 1f)
        WoSSystems.getInstance().itemDelivery.give(p, citemManager.personalize(give, p), "Picked up decoration")
    }

    private fun handleCitemPlacement(e: PlayerInteractEvent, p: Player, item: ItemStack, action: Action) {
        if (!action.isRightClick) return

        val data = item.itemMeta.persistentDataContainer
        val placeable = data.get(Keys.PLACEABLE.get(), PersistentDataType.INTEGER) ?: 0

        if (placeable <= 0) return
        val target = e.clickedBlock ?: return

        val above = target.getRelative(BlockFace.UP)

        if (!above.type.isAir) return

        val spawnLoc = target.location.add(0.0, 1.0, 0.0)

        if (hub.citemDAO.isItemDisplay(spawnLoc)) return
        if (isOnCooldown(p)) return
        updateCooldown(p)

        // The display placement is a citem placement too: refused on a configured live server,
        // but only where staging would really place (a click on a door or chest is left alone)
        if (CitemRules.placeRefused(WoSCore.identity())) {
            e.isCancelled = true
            Utils.error(p, "citems", "no-place-live")
            return
        }

        // The item becomes a display: a block item (a head, a banner) must not also be placed as a block
        e.isCancelled = true
        placeCitemDisplay(p, spawnLoc, data)

        if (p.gameMode != GameMode.CREATIVE) {
            item.amount = item.amount - 1
        }
    }

    private fun placeCitemDisplay(p: Player, loc: Location, data: PersistentDataContainer) {
        val id = data.get(Keys.ID.get(), PersistentDataType.STRING)

        citemDisplays.spawnItemDisplay(loc, id, p)

        val type = data.get(Keys.PLACEABLE.get(), PersistentDataType.INTEGER)!!

        val mat = if (type == CitemRules.PLACE_SMALL) {
            Material.DEAD_TUBE_CORAL_FAN
        } else if (type == CitemRules.PLACE_NORMAL) {
            Material.BARRIER
        } else {
            Material.AIR
        }

        val block = loc.block
        block.type = mat

        val blockData = block.blockData
        if (blockData is Waterlogged) {
            blockData.isWaterlogged = false
            block.blockData = blockData
        }

        p.playSound(loc, Sound.BLOCK_CANDLE_PLACE, 1f, 1f)
    }

    private fun handleCitemActions(e: PlayerInteractEvent, p: Player, action: Action, item: ItemStack) {
        when (action) {
            Action.RIGHT_CLICK_AIR, Action.RIGHT_CLICK_BLOCK -> rightClickAction(p)
            Action.LEFT_CLICK_AIR, Action.LEFT_CLICK_BLOCK -> leftClickAction(p)
            else -> {}
        }

        // Unusable: the item itself does nothing (no placing, eating, throwing, equipping).
        // The clicked block still reacts (a door opens), and the actions above have run.
        if (action.isRightClick && isUnusable(item)) {
            e.setUseItemInHand(Event.Result.DENY)
        }
    }

    private fun isOnCooldown(p: Player): Boolean {
        val current = System.currentTimeMillis()
        val last = displayCooldowns.getOrDefault(p.uniqueId, 0L)
        return current - last < 250
    }

    private fun updateCooldown(p: Player) {
        displayCooldowns[p.uniqueId] = System.currentTimeMillis()
    }

    fun leftClickAction(p: Player) {
        val item = p.inventory.itemInMainHand
        if (!item.hasItemMeta()) return
        val meta = item.itemMeta ?: return

        val data = meta.persistentDataContainer
        val actionId = data.get(Keys.LEFT_ACTION.get(), PersistentDataType.STRING)
        if (actionId != null) {
            interactionManager.triggerByClick(actionId, p, null)
        }
    }

    fun rightClickAction(p: Player) {
        val item = p.inventory.itemInMainHand
        if (!item.hasItemMeta()) return
        val meta = item.itemMeta ?: return

        val data = meta.persistentDataContainer
        val actionId = data.get(Keys.RIGHT_ACTION.get(), PersistentDataType.STRING)
        if (actionId != null) {
            interactionManager.triggerByClick(actionId, p, null)
        }
    }

    @EventHandler
    fun onSwapHands(e: InventoryClickEvent) {
        if (e.click == ClickType.SWAP_OFFHAND) {
            val item = e.currentItem
            if (!citemManager.isCitem(item)) {
                return
            }
            val meta = item!!.itemMeta ?: return

            val pdc = meta.persistentDataContainer
            val pagesJson = pdc.get(CitemBuilder.KEY_LORE_PAGES, PersistentDataType.STRING)
            val p = e.whoClicked
            if (pagesJson == null || p !is Player) {
                return
            }
            val pages = JsonParser.parseString(pagesJson).asJsonArray
            if (pages.size() < 2) {
                return // one page: nothing to switch, F swaps hands as usual
            }

            e.isCancelled = true

            val currentRaw = pdc.get(CitemBuilder.KEY_LORE_PAGE, PersistentDataType.INTEGER)
            val current = currentRaw ?: 0
            val next = (current + 1) % pages.size()
            val font = true == pdc.get(CitemBuilder.KEY_CUSTOM_FONT, PersistentDataType.BOOLEAN)

            meta.lore(citemManager.lorePage(pagesJson, next, font, p))
            pdc.set(CitemBuilder.KEY_LORE_PAGE, PersistentDataType.INTEGER, next)
            // Back into the slot it was clicked in (never the main hand: that overwrote the held item)
            item.itemMeta = meta
            e.currentItem = item
        }
    }

    private companion object {
        /** Whether the item has the unusable flag: its actions run, but it can't be placed, eaten, thrown … */
        fun isUnusable(item: ItemStack?): Boolean {
            if (item == null || !item.hasItemMeta()) return false
            return true == item.itemMeta.persistentDataContainer.get(Keys.UNUSABLE.get(), PersistentDataType.BOOLEAN)
        }

        /**
         * Whether the item has the unplaceable flag: it can't be placed as a block,
         * and everything else it does (eating a consumable one, its actions) stays.
         */
        fun isUnplaceable(item: ItemStack?): Boolean {
            if (item == null || !item.hasItemMeta()) return false
            return true == item.itemMeta.persistentDataContainer.get(Keys.UNPLACEABLE.get(), PersistentDataType.BOOLEAN)
        }
    }
}
