package me.hektortm.wossystems.systems.fishing

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.fishing.model.FishingItem
import me.hektortm.wossystems.systems.quests.QuestHooks
import me.hektortm.wossystems.util.Operations
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import java.util.logging.Level

/**
 * What happens after a catch was picked and its item given (steps 6 and 7 of a cast): the journal, the
 * catch stat, XP and level-ups, the message, the announcement, the quest event and the catch's commands.
 * Every step runs on its own: one that fails is logged (with the step, catch and player) and the next
 * one still runs, so a failing journal write never withholds the catch's commands (its rewards).
 */
class FishingCast(private val plugin: WoSSystems, private val hub: DAOHub) {

    /**
     * @param itemName the item's plain display name
     * @param amount   how many the player really got
     * @param size     the rolled size in cm, or null
     */
    fun finish(player: Player, catch: FishingItem, itemName: String, amount: Int, size: Double?, regions: List<String>) {
        val id = catch.id ?: return
        val settings = hub.fishingDAO.settings()
        val uuid = player.uniqueId
        var first = false

        // 1. journal (first catch -> "New!")
        guarded(player, id, "journal") { first = hub.fishingJournal.record(player, id, amount, size) }

        // 2. catch stat
        guarded(player, id, "catch stat") {
            if (settings.catchStat.isNotBlank()) plugin.statsManager.modifyStat(uuid, settings.catchStat, amount.toLong(), Operations.GIVE)
        }

        // 3. XP stat and a message for every level reached
        guarded(player, id, "xp and levels") {
            if (settings.levelsOn && catch.xp > 0) {
                val before = hub.statsDAO.getPlayerStatValue(uuid, settings.xpStat)
                plugin.statsManager.modifyStat(uuid, settings.xpStat, catch.xp.toLong(), Operations.GIVE)
                val after = hub.statsDAO.getPlayerStatValue(uuid, settings.xpStat)
                for (level in FishingRules.levelsGained(before, after, settings.levels)) {
                    Utils.success(player, LANG, "level-up", "%level%", level.toString())
                }
            }
        }

        // 4. the catch message
        guarded(player, id, "message") {
            val rarityName = rarityName(catch)
            val sizePart = size?.let { plugin.langManager.getMessage(LANG, "size-part").replace("%size%", FishingRules.sizeText(it)) } ?: ""
            val newPart = if (first) plugin.langManager.getMessage(LANG, "new") else ""
            Utils.success(
                player, LANG, "caught",
                "%color%", FishingRules.colorOf(rarityName), "%amount%", amount.toString(), "%item%", itemName,
                "%size%", sizePart, "%new%", newPart,
            )
        }

        // 5. the announcement to everyone
        guarded(player, id, "announcement") {
            val from = settings.announceFrom
            if (from != null && catch.rarity >= from) {
                val rarityName = rarityName(catch)
                val color = FishingRules.colorOf(rarityName)
                for (other in Bukkit.getOnlinePlayers()) {
                    Utils.success(other, LANG, "announce", "%player%", player.name, "%color%", color, "%rarity%", rarityName, "%item%", itemName)
                }
            }
        }

        // 6. the quest event
        guarded(player, id, "quest event") {
            QuestHooks.report(
                player, "fishing", "caught",
                mapOf(
                    "fish" to id,
                    "rarity" to catch.rarity.key,
                    "amount" to amount.toString(),
                    "size" to (size?.let { FishingRules.sizeText(it) } ?: ""),
                    "new" to first.toString(),
                    "region" to FishingRules.eventRegion(catch, regions),
                ),
            )
        }

        // 7. the catch's own commands, last
        guarded(player, id, "commands") {
            if (catch.commands.isNotEmpty()) {
                plugin.actionHandler.executeActions(
                    player, FishingRules.fill(catch.commands, amount, size), ActionHandler.SourceType.FISHING, id, null,
                )
            }
        }
    }

    private fun rarityName(catch: FishingItem): String = plugin.langManager.getMessage(LANG, "rarity." + catch.rarity.key)

    /** Runs one step; a failure is logged with its name, the catch and the player, and the next step still runs. */
    private fun guarded(player: Player, fishId: String, step: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            plugin.logger.log(Level.SEVERE, "[Fishing] step '$step' of the catch '$fishId' failed for ${player.name}", e)
        }
    }

    companion object {
        const val LANG = "fishing"
    }
}
