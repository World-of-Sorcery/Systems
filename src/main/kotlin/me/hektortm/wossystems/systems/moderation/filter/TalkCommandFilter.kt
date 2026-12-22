package me.hektortm.wossystems.systems.moderation.filter

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.systems.moderation.MuteRules
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerCommandPreprocessEvent

/**
 * Vanilla's ways to talk, after the mute check. `/me` and `/say` are public but no chat: with a filtered word they are
 * refused. `/minecraft:msg` and its like become the plugin's `/msg`, so a report can show them.
 */
class TalkCommandFilter(private val filter: ChatFilter) : Listener {

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    fun onCommand(event: PlayerCommandPreprocessEvent) {
        MuteRules.asPluginMsg(event.message)?.let { event.message = it }
        val text = PUBLIC.matchEntire(event.message)?.groupValues?.get(1) ?: return
        if (filter.check(event.player, text).line.hits.isEmpty()) return
        event.isCancelled = true
        Utils.error(event.player, "moderation", "error.filtered")
    }

    private companion object {
        val PUBLIC = Regex("/(?:minecraft:)?(?:me|say)\\s+(.+)", RegexOption.IGNORE_CASE)
    }
}
