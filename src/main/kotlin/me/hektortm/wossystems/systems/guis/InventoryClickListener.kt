package me.hektortm.wossystems.systems.guis

import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.chat.NicknameManager
import me.hektortm.wossystems.systems.economy.EcoManager
import me.hektortm.wossystems.systems.economy.cmd.Coinflip
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.inventory.meta.SkullMeta
import java.util.UUID

/**
 * Clicks in the coinflip challenge list and the staff's nickname request menu (both known by their title).
 * Every other click in any inventory leaves after one look at the title.
 */
@Suppress("DEPRECATION") // getTitle / getOwningPlayer, as before
class InventoryClickListener(
    private val ecoManager: EcoManager,
    private val coinflipCommand: Coinflip,
    private val lang: LangManager,
    private val nickRequests: Map<UUID, String>,
    private val nickManager: NicknameManager,
    @Suppress("UNUSED_PARAMETER") hub: DAOHub, // as WoSSystems passes it
) : Listener {

    @EventHandler
    fun onInventoryClick(event: InventoryClickEvent) {
        val player = event.whoClicked as? Player ?: return
        event.clickedInventory ?: return
        val title = event.view.title
        val coinflip = title.equals(lang.getMessage("economy", "coinflip.gui.title"), ignoreCase = true)
        val nickRequestMenu = !coinflip && title.equals(lang.getMessage("nicknames", "nick.gui.title"), ignoreCase = true)
        if (!coinflip && !nickRequestMenu) return
        if (coinflip) {
            event.isCancelled = true

            val clickedItem = event.currentItem
            if (clickedItem == null || clickedItem.type != Material.PLAYER_HEAD) return

            val meta = clickedItem.itemMeta as SkullMeta?
            if (meta == null || meta.owningPlayer == null) {
                Utils.error(player, "economy", "error.challenge-not-found")
                return
            }

            val challengerUUID = meta.owningPlayer!!.uniqueId

            if (player.uniqueId == challengerUUID) {
                coinflipCommand.cancelChallenge(player)
                return
            }

            if (!coinflipCommand.challengeQueue.containsKey(challengerUUID)) {
                Utils.error(player, "economy", "error.challenge-not-found")
                return
            }

            val challenger = Bukkit.getPlayer(challengerUUID)
            if (challenger == null) {
                Utils.error(player, "economy", "error.challenger-offline")
                return
            }
            val challenge = coinflipCommand.challengeQueue[challengerUUID]!!

            if (!ecoManager.hasEnoughCurrency(player.uniqueId, "gold", challenge.amount.toLong())) {
                Utils.error(player, "economy", "error.funds")
                return
            }

            player.closeInventory()
            coinflipCommand.acceptChallenge(player, challenger)
        }
        if (nickRequestMenu) {
            event.isCancelled = true // Cancel all inventory actions in this GUI

            val item = event.currentItem
            if (item == null || item.type != Material.PLAYER_HEAD) {
                return // If the clicked item is null or not a player head, exit
            }

            val meta = item.itemMeta as SkullMeta?
            if (meta == null || meta.owningPlayer == null) {
                return // If metadata or owning player is invalid, exit
            }

            val requesterUUID = meta.owningPlayer!!.uniqueId

            val p = Bukkit.getOfflinePlayer(requesterUUID)
            val p1 = Bukkit.getPlayer(requesterUUID)
            val ct = event.click

            val nick = nickRequests[requesterUUID]

            val isReserved = nickManager.reservedNicks.values.any { it.equals(nick, ignoreCase = true) }

            if (isReserved) {
                val reservedBy = nickManager.reservedNicks.entries.firstOrNull { it.value.equals(nick, ignoreCase = true) }?.key

                // If the nickname is reserved by someone else, show a warning
                if (reservedBy != null && reservedBy != requesterUUID) {
                    nickManager.denyNicknameChange(p)
                }
            }

            // Handle left and right clicks
            if (ct == ClickType.LEFT || ct == ClickType.SHIFT_LEFT) {
                nickManager.approveNicknameChange(p.uniqueId)
                if (nick!! == "reset") {
                    Utils.successMsg1Value(p1, "nicknames", "nick.approved-reset", "%nick%", nick)
                    Utils.successMsg1Value(player, "nicknames", "nick.approved-reset-staff", "%player%", p1!!.name)
                    player.closeInventory()
                    return
                }
                Utils.successMsg1Value(p1, "nicknames", "nick.approved", "%nick%", nick)
                Utils.successMsg1Value(player, "nicknames", "nick.approved-staff", "%player%", p1!!.name)
            } else if (ct == ClickType.RIGHT || ct == ClickType.SHIFT_RIGHT) {
                nickManager.denyNicknameChange(p)
                Utils.successMsg1Value(p1, "nicknames", "nick.declined", "%nick%", nick)
                Utils.successMsg1Value(player, "nicknames", "nick.declined-staff", "%player%", p1!!.name)
            }

            // Close the player's inventory after the action
            player.closeInventory()
        }
    }
}
