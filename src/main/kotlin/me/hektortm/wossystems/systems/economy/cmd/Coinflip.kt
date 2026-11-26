package me.hektortm.wossystems.systems.economy.cmd

import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.economy.EcoManager
import me.hektortm.wossystems.systems.economy.model.Challenge
import me.hektortm.wossystems.util.Operations
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.event.Listener
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import java.util.Locale
import java.util.UUID

/** `/coinflip <amount> <heads|tails>` offers a gold bet; `/coinflip` lists the open ones to accept. */
class Coinflip(private val ecoManager: EcoManager, private val plugin: WoSSystems, private val lang: LangManager) : CommandExecutor, Listener {

    /** Open challenges by challenger. */
    @JvmField
    var challengeQueue: MutableMap<UUID, Challenge> = HashMap()

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (!PermissionUtil.isPlayer(sender)) return true
        if (!PermissionUtil.hasPermission(sender, Permissions.ECONOMY_COINFLIP)) return true

        val p = sender as Player

        if (args.isEmpty()) {
            openChallengeMenu(p) // no arguments: show the open challenges
            return true
        }

        if (args.size < 2) {
            Utils.error(p, "economy", "error.coinflip-usage")
            return true
        }

        val amount = args[0].toIntOrNull()
        if (amount == null) {
            Utils.error(p, "economy", "error.invalid-amount")
            return true
        }

        if (amount <= 0) {
            Utils.error(p, "economy", "error.invalid-amount-positive")
            return true
        }

        if (!ecoManager.hasEnoughCurrency(p.uniqueId, "gold", amount.toLong())) {
            Utils.error(p, "economy", "error.funds")
            return true
        }

        val choice = args[1].lowercase(Locale.ROOT)
        if (choice != "heads" && choice != "tails") {
            Utils.error(p, "economy", "error.coinflip-usage")
            return true
        }

        challengeQueue[p.uniqueId] = Challenge(p.uniqueId, amount, choice)
        Utils.successMsg2Values(p, "economy", "coinflip.created", "%amount%", amount.toString(), "%choice%", choice)
        return true
    }

    @Suppress("DEPRECATION") // legacy-text inventory title, name and lore, as before
    private fun openChallengeMenu(p: Player) {
        if (challengeQueue.isEmpty()) {
            Utils.error(p, "economy", "error.no-challenges")
            return
        }

        val menu = Bukkit.createInventory(null, 27, lang.getMessage("economy", "coinflip.gui.title"))
        for ((uuid, challenge) in challengeQueue) {
            val challenger = Bukkit.getPlayer(uuid) ?: continue

            val head = ItemStack(Material.PLAYER_HEAD)
            val meta = head.itemMeta as SkullMeta

            val action = if (p.uniqueId == challenger.uniqueId) {
                lang.getMessage("economy", "coinflip.cancel")
            } else {
                lang.getMessage("economy", "coinflip.accept")
            }

            meta.owningPlayer = challenger
            meta.setDisplayName(lang.getMessage("economy", "coinflip.gui.name").replace("%player%", challenger.name))
            meta.lore = listOf(
                lang.getMessage("economy", "coinflip.gui.bet").replace("%amount%", challenge.amount.toString()),
                lang.getMessage("economy", "coinflip.gui.choice").replace("%choice%", challenge.choice),
                "",
                action,
            )
            head.itemMeta = meta

            menu.addItem(head)
        }

        p.openInventory(menu)
    }

    fun acceptChallenge(acceptor: Player, challenger: Player) {
        val challenge = challengeQueue[challenger.uniqueId]
        if (challenge == null) {
            Utils.error(acceptor, "economy", "error.challenge-not-found")
            return
        }

        val amount = challenge.amount.toLong()

        if (!ecoManager.hasEnoughCurrency(challenger.uniqueId, "gold", amount)) {
            Utils.error(challenger, "economy", "error.coinflip-funds-challenger")
            Utils.error(acceptor, "economy", "error.coinflip-funds-acceptor")
            challengeQueue.remove(challenger.uniqueId)
            return
        }

        if (!ecoManager.hasEnoughCurrency(acceptor.uniqueId, "gold", amount)) {
            Utils.error(acceptor, "economy", "error.funds")
            return
        }

        val scheduler = Bukkit.getScheduler()
        scheduler.runTaskLater(plugin, Runnable { sendFlipping(acceptor, challenger) }, 0L)
        scheduler.runTaskLater(plugin, Runnable { sendFlipping(acceptor, challenger) }, 20L)
        scheduler.runTaskLater(plugin, Runnable { sendFlipping(acceptor, challenger) }, 40L)
        scheduler.runTaskLater(plugin, Runnable { resolveChallenge(acceptor, challenger, challenge) }, 60L)
    }

    private fun sendFlipping(acceptor: Player, challenger: Player) {
        Utils.successMsg(acceptor, "economy", "coinflip.flipping")
        Utils.successMsg(challenger, "economy", "coinflip.flipping")
        acceptor.playSound(acceptor, Sound.UI_BUTTON_CLICK, 1f, 1f)
        challenger.playSound(challenger, Sound.UI_BUTTON_CLICK, 1f, 1f)
    }

    private fun resolveChallenge(acceptor: Player, challenger: Player, challenge: Challenge) {
        challengeQueue.remove(challenger.uniqueId)

        // Deduct gold from both players
        val amount = challenge.amount
        ecoManager.modifyCurrency(acceptor.uniqueId, "gold", amount.toLong(), Operations.TAKE, "coinflip", null)
        ecoManager.modifyCurrency(challenger.uniqueId, "gold", amount.toLong(), Operations.TAKE, "coinflip", null)

        // Determine winner
        val result = if (randomInt(2, 1) == 1) "heads" else "tails"
        val winner = if (result == challenge.choice) challenger else acceptor
        val loser = if (winner == challenger) acceptor else challenger

        // Transfer gold
        val winnings = amount * 2
        ecoManager.modifyCurrency(winner.uniqueId, "gold", winnings.toLong(), Operations.GIVE, "coinflip", null)

        // Notify players
        Utils.successMsg2Values(winner, "economy", "coinflip.win", "%result%", result, "%amount%", winnings.toString())
        Utils.successMsg1Value(loser, "economy", "coinflip.loss", "%result%", result)
        winner.playSound(winner, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f)
        loser.playSound(loser, Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 2f)
        Bukkit.getScheduler().runTaskLater(plugin, Runnable { loser.playSound(loser, Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 1f) }, 5L)
    }

    fun cancelChallenge(p: Player) {
        challengeQueue.remove(p.uniqueId)
        Utils.successMsg(p, "economy", "coinflip.cancelled")
        p.closeInventory()
    }

    private fun randomInt(max: Int, min: Int): Int = (Math.random() * (max - min + 1)).toInt() + min

    fun getChallengeQueue(): Map<UUID, Challenge> = challengeQueue
}
