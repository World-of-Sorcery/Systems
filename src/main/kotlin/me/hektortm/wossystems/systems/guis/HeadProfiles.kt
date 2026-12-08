package me.hektortm.wossystems.systems.guis

import com.destroystokyo.paper.profile.PlayerProfile
import org.bukkit.Bukkit
import org.bukkit.plugin.Plugin
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Player-head profiles by player name. An online player's profile (with their
 * skin) is used right away. Anyone else is looked up once at Mojang, off the
 * main thread, and cached; until that lookup is done (and for names that don't
 * exist) the head gets a name-only profile, and the next draw shows the skin.
 */
class HeadProfiles(private val plugin: Plugin) {

    private data class Entry(val profile: PlayerProfile, val at: Long)

    private val cache: MutableMap<String, Entry> = ConcurrentHashMap()
    private val looking: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun profile(name: String): PlayerProfile {
        val online = Bukkit.getPlayerExact(name)
        if (online != null) return online.playerProfile

        val key = name.lowercase(Locale.ROOT)
        val cached = cache[key]
        if (cached != null && System.currentTimeMillis() - cached.at < TTL_MS) return cached.profile

        if (looking.add(key)) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
                try {
                    val found = Bukkit.createProfile(name)
                    found.complete(true) // blocking Mojang lookup: never on the main thread
                    cache[key] = Entry(found, System.currentTimeMillis())
                } finally {
                    looking.remove(key)
                }
            })
        }
        return cached?.profile ?: Bukkit.createProfile(name)
    }

    private companion object {
        const val TTL_MS = 6 * 60 * 60 * 1000L // skins rarely change
    }
}
