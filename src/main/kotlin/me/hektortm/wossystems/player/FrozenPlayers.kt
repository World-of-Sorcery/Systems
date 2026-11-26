package me.hektortm.wossystems.player

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger
import java.util.regex.Pattern

/**
 * Players whose data this server must no longer write: another server took them over
 * (the session hand-off, see [Handoff]). [ApiWriter] asks [drops]
 * before queueing a write; a write for a frozen player is dropped with one log line.
 *
 * A write belongs to a player when its path is `/v1/players/<uuid>/...`
 * (stats, unlockables, cosmetics, cooldowns, quests, profile, nickname). Economy
 * transactions and transfers (`/v1/economy/...`) always pass: they are idempotent
 * deltas that cannot overwrite anything, and dropping them would lose currency. Writes
 * queued **before** the freeze are not affected: they are flushed by
 * `AsyncWriteQueue.barrier()` before the lease is released.
 *
 * The freeze only lasts while the player is released but still connected here: it ends
 * when they leave this server ([Handoff.playerLeft]) or take the lease here again.
 */
class FrozenPlayers(private val log: Logger) {

    private val frozen: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    fun freeze(uuid: UUID) {
        if (frozen.add(uuid)) log.info("[Handoff] $uuid is frozen here: further writes for this player are dropped")
    }

    fun unfreeze(uuid: UUID) {
        frozen.remove(uuid)
    }

    fun isFrozen(uuid: UUID): Boolean = frozen.contains(uuid)

    /** True (and logs one line) when this write is for a frozen player and must not be sent. */
    @Suppress("UNUSED_PARAMETER") // body: part of the call every writer makes
    fun drops(method: String, path: String, body: Any?): Boolean {
        if (frozen.isEmpty()) return false
        val owner = frozenOwner(path) ?: return false
        log.warning("[Handoff] dropped write for $owner (held by another server): $method $path")
        return true
    }

    private fun frozenOwner(path: String): UUID? {
        val m = PLAYER_PATH.matcher(path)
        if (!m.matches()) return null
        val u = parse(m.group(1))
        return if (u != null && frozen.contains(u)) u else null
    }

    private companion object {
        val PLAYER_PATH: Pattern = Pattern.compile("^/v1/players/([0-9a-fA-F-]{36})(?:[/?].*)?$")

        fun parse(s: String): UUID? =
            try {
                UUID.fromString(s)
            } catch (e: IllegalArgumentException) {
                null
            }
    }
}
