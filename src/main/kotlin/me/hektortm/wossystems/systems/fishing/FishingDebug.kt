package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.debug.DebugFormat
import me.hektortm.wossystems.systems.fishing.model.FishingItem
import org.bukkit.entity.Player
import java.util.Locale

/** Debug mode: what was in a player's pool, each catch's chance, and what kept the others out (step 8 of a cast). */
class FishingDebug(private val plugin: WoSSystems, private val hub: DAOHub) {

    fun show(
        player: Player,
        pool: List<Pair<FishingItem, Double>>,
        picked: FishingItem?,
        regions: List<String>,
        level: Int,
        luck: Double,
    ) {
        val settings = hub.fishingDAO.settings()
        val detail = "pool ${pool.size} · luck ${FishingRules.sizeText(luck)}" + if (settings.levelsOn) " · level $level" else ""
        player.sendMessage(DebugFormat.header("fishing", picked?.id ?: "nothing", detail, if (regions.isEmpty()) "no region" else regions.joinToString(",")))
        val chances = FishingRules.chances(pool)
        for ((item, _) in pool) {
            val chance = String.format(Locale.ROOT, "%.2f", chances[item.id ?: ""] ?: 0.0)
            player.sendMessage(DebugFormat.note("§a✔ §f${item.id} §7${item.rarity.key} §e$chance%"))
        }
        val inPool = pool.map { it.first.id }.toSet()
        for (item in hub.fishingDAO.all().sortedBy { it.id }) {
            if (item.id in inPool) continue
            val why = FishingRules.leftOut(item, regions, level, settings.levelsOn) { hub.citemDAO.citemExists(it) }
            when (why) {
                FishingRules.LeftOut.NO_ITEM -> player.sendMessage(DebugFormat.note("§c✘ §f${item.id} §7item '${item.citem}' does not exist"))
                FishingRules.LeftOut.REGION -> player.sendMessage(DebugFormat.note("§c✘ §f${item.id} §7only in ${item.regions.joinToString(",")}"))
                FishingRules.LeftOut.LEVEL -> player.sendMessage(DebugFormat.note("§c✘ §f${item.id} §7needs fishing level ${item.minLevel}"))
                null -> {
                    player.sendMessage(DebugFormat.note("§c✘ §f${item.id} §7conditions (${item.matchtype})"))
                    for (c in hub.fishingDAO.conditions(item.id ?: continue)) {
                        player.sendMessage(
                            DebugFormat.condition(
                                c.name, c.value, c.parameter,
                                plugin.conditionHandler.evaluate(player, c, null), plugin.conditionHandler.actual(player, c, null),
                            ),
                        )
                    }
                }
            }
        }
    }
}
