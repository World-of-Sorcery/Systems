package me.hektortm.wossystems.systems.stats

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.stats.model.GlobalStat
import me.hektortm.wossystems.systems.stats.model.Stat
import me.hektortm.wossystems.util.Operations
import org.bukkit.OfflinePlayer
import java.util.UUID
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

/**
 * Service layer for the player stat and global stat systems.
 *
 * Delegates all persistence and arithmetic to [StatsDAO] via the [DAOHub].
 * Errors are logged at SEVERE level but never propagated to callers; on failure
 * the method returns a safe default (typically `0` or `false`).
 */
class StatsManager(private val hub: DAOHub) {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    /** Applies an arithmetic operation (give/take/set/reset) to a player's stat value. */
    fun modifyStat(uuid: UUID, id: String, amount: Long, operation: Operations) {
        try {
            hub.statsDAO.modifyPlayerStat(uuid, id, amount, operation)
        } catch (e: Exception) {
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Error modifying stat: $e")
        }
    }

    /** Applies an arithmetic operation (give/take/set/reset) to a global stat value. */
    fun modifyGlobalStat(id: String, amount: Long, operation: Operations) {
        try {
            hub.statsDAO.modifyGlobalStatValue(id, amount, operation)
        } catch (e: Exception) {
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Error modifying global stat: $e")
        }
    }

    /** All player stat definitions, by id. */
    fun getStats(): Map<String, Stat> = hub.statsDAO.getAllStats()

    /** All global stat definitions, by id. */
    fun getGlobalStats(): Map<String, GlobalStat> = hub.statsDAO.getAllGlobalStats()

    /** `true` if the player's value for the stat has reached its cap; `false` on error or if uncapped. */
    fun isLimit(uuid: UUID, id: String): Boolean =
        try {
            hub.statsDAO.isStatLimitReached(uuid, id)
        } catch (e: Exception) {
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Error checking player stat limit: $e")
            false
        }

    /** `true` if the global stat has reached its cap; `false` on error or if uncapped. */
    fun isGlobalLimit(id: String): Boolean =
        try {
            hub.statsDAO.isGlobalStatLimitReached(id)
        } catch (e: Exception) {
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Error checking global stat limit: $e")
            false
        }

    /** The player's current value for the stat, or `0` on error. */
    fun getPlayerStat(playerUUID: UUID, statId: String?): Long =
        try {
            hub.statsDAO.getPlayerStatValue(playerUUID, statId!!) // null: logged and 0, as before
        } catch (e: Exception) {
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Error fetching player stat value: $e")
            0
        }

    /** The current value of the global stat, or `0` on error. */
    fun getGlobalStatValue(id: String?): Long =
        try {
            hub.statsDAO.getGlobalStatValue(id!!) // null: logged and 0, as before
        } catch (e: Exception) {
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Error fetching global stat value: $e")
            0
        }

    /** The configured maximum of the stat, or `0` if it is not found or on error. */
    fun getStatMax(statId: String): Long =
        try {
            getStats()[statId]?.max ?: 0
        } catch (e: Exception) {
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Error fetching stat max: $e")
            0
        }

    /** `true` if the player's value for the stat is at least `amount`. */
    fun hasStatValue(player: OfflinePlayer, id: String, amount: Long): Boolean = hub.statsDAO.getPlayerStatValue(player.uniqueId, id) >= amount

    /** The configured maximum of the global stat, or `0` if it is not found or on error. */
    fun getGlobalStatMax(id: String): Long =
        try {
            getGlobalStats()[id]?.max ?: 0
        } catch (e: Exception) {
            plugin.writeLog(LOG_NAME, Level.SEVERE, "Error fetching global stat max: $e")
            0
        }

    private companion object {
        const val LOG_NAME = "StatsManager"
    }
}
