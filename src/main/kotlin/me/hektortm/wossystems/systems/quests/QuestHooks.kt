package me.hektortm.wossystems.systems.quests

import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.util.UUID

/**
 * Where the game's systems report what a player did, for quests waiting on it
 * ([QuestEvents]). A no-op until the quest engine has started (so DAOs and
 * their unit tests can call it freely); a report from another thread is moved to
 * the server thread.
 */
object QuestHooks {

    @Volatile private var engine: QuestEngine? = null
    @Volatile private var plugin: Plugin? = null

    @JvmStatic
    fun install(owner: Plugin?, e: QuestEngine?) {
        plugin = owner
        engine = e
    }

    @JvmStatic
    fun report(uuid: UUID, source: String, entry: String, facts: Map<String, String?>) {
        val e = engine
        val p = plugin
        if (e == null || p == null) return
        if (Bukkit.isPrimaryThread()) {
            val player = Bukkit.getPlayer(uuid)
            if (player != null) e.report(player, source, entry, facts)
            return
        }
        Bukkit.getScheduler().runTask(p, Runnable {
            val player = Bukkit.getPlayer(uuid)
            if (player != null) e.report(player, source, entry, facts)
        })
    }

    @JvmStatic
    fun report(player: Player, source: String, entry: String, facts: Map<String, String?>) {
        report(player.uniqueId, source, entry, facts)
    }
}
