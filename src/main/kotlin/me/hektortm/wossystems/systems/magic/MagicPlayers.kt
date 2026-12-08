package me.hektortm.wossystems.systems.magic

import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSessions
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Every online player's [MagicData]: built from the session at load (start values
 * from the settings for a player without magic data), saved with `PUT
 * /v1/players/{uuid}/magic` when it changed — at most every 30 s, and when the player
 * leaves. Learning / forgetting is written at once.
 */
class MagicPlayers(plugin: Plugin, sessions: PlayerSessions, private val writer: ApiWriter, private val stores: MagicStores) {

    private val online = ConcurrentHashMap<UUID, MagicData>()

    init {
        sessions.onLoad(::load)
        sessions.onReset(::load) // "Reset my test progress": the fresh session replaces the data
        sessions.onLeaving(::flush)
        sessions.onUnload { online.remove(it.uuid()) }
        plugin.server.scheduler.runTaskTimer(plugin, Runnable { online.keys.forEach(::flush) }, SAVE_EVERY_TICKS, SAVE_EVERY_TICKS)
    }

    private fun load(s: PlayerSession) {
        online[s.uuid()] = MagicData.fromSession(s.magic, s.spells, s.spellProgress, stores.settings)
    }

    /** The player's magic, or null while their session isn't loaded. */
    fun data(uuid: UUID): MagicData? = online[uuid]

    fun data(p: Player): MagicData? = data(p.uniqueId)

    /** Learns a spell (and puts it in the first free ring slot); false when already known or offline. */
    fun learn(uuid: UUID, spellId: String): Boolean {
        val d = online[uuid]
        if (d == null || !d.learn(spellId)) return false
        writer.put("/v1/players/" + ApiWriter.seg(uuid) + "/spells/" + ApiWriter.seg(spellId), mapOf<String, Any>())
        flush(uuid)
        return true
    }

    fun forget(uuid: UUID, spellId: String): Boolean {
        val d = online[uuid]
        if (d == null || !d.forget(spellId)) return false
        writer.delete("/v1/players/" + ApiWriter.seg(uuid) + "/spells/" + ApiWriter.seg(spellId))
        flush(uuid)
        return true
    }

    /** Saves the player's magic when it changed since the last save. */
    fun flush(uuid: UUID) {
        val d = online[uuid]
        if (d != null && d.takeDirty()) writer.put("/v1/players/" + ApiWriter.seg(uuid) + "/magic", d.body())
    }

    /** The players whose magic is loaded. */
    fun onlineIds(): Set<UUID> = online.keys

    private companion object {
        const val SAVE_EVERY_TICKS = 30 * 20L
    }
}
