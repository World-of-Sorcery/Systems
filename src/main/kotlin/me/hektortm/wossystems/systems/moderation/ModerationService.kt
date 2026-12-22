package me.hektortm.wossystems.systems.moderation

import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.player.PlayerSession
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executor
import java.util.logging.Logger

/**
 * Applies new and revoked moderation entries on this server: the session's mute, ban and warnings, the disconnect, and
 * the line for staff. A command applies its own entry at once; every server, that one too, also gets the API's
 * message about it, so an entry (and its revoked version) counts only the first time.
 */
class ModerationService(
    private val client: ModerationClient,
    private val texts: ModerationTexts,
    private val session: (UUID) -> PlayerSession?,
    private val online: () -> Collection<Player>,
    private val kick: (Player, Component) -> Unit,
    private val showWarnings: (Player) -> Unit,
    private val onMain: Executor,
    private val now: () -> Instant,
    private val log: Logger,
) : Listener {

    /** `"<id>:<revoked>"` of the last [REMEMBERED] applied entries; main thread only. */
    private val applied = LinkedHashSet<String>()

    /** Any thread: the API says that this entry is new or was revoked. */
    fun onWebhook(id: String) {
        val number = id.toLongOrNull() ?: return log.warning("[Moderation] message with a bad id: $id")
        client.entry(number).whenComplete { entry, err ->
            if (err != null) log.warning("[Moderation] entry $number could not be read, nothing applied here: ${err.cause?.message ?: err.message}")
            else onMain.execute { apply(entry) }
        }
    }

    /** Main thread. Does nothing the second time. */
    fun apply(entry: ModerationEntry) {
        val revoked = entry.revokedAt != null
        if (!revoked && "${entry.id}:true" in applied) return // read before it was revoked, arrived after
        if (!applied.add("${entry.id}:$revoked")) return
        if (applied.size > REMEMBERED) applied.remove(applied.first())

        // The session exists a moment before the player does: enforceAtJoin sees what is set meanwhile.
        session(entry.player)?.let { applyTo(it, online().find { p -> p.uniqueId == entry.player }, entry) }
        if (entry.kind != EntryKind.NOTE) tellStaff(entry)
    }

    private fun applyTo(s: PlayerSession, player: Player?, e: ModerationEntry) {
        val revoked = e.revokedAt != null
        when (e.kind) {
            EntryKind.NOTE -> {}
            EntryKind.MUTE -> {
                val current = s.mute?.id
                if (revoked && current == e.id) {
                    s.mute = null
                    player?.sendMessage(texts.unmuted())
                } else if (!revoked && (current == null || current <= e.id)) {
                    s.mute = e
                    player?.sendMessage(texts.muted(e, now()))
                }
            }
            EntryKind.BAN -> {
                if (revoked) {
                    if (s.ban?.id == e.id) s.ban = null
                } else {
                    s.ban = e
                    if (player != null) enforceAtJoin(player)
                }
            }
            EntryKind.KICK -> if (!revoked && player != null) kick(player, texts.kickScreen(e))
            EntryKind.WARNING -> {
                if (revoked) s.warnings.removeIf { it.id == e.id }
                else if (s.warnings.none { it.id == e.id }) {
                    s.warnings.add(e)
                    player?.let(showWarnings)
                }
            }
        }
    }

    private fun tellStaff(e: ModerationEntry) {
        val by = if (e.revokedAt == null) e.actor else e.revokedBy
        val line = texts.staffLine(e)
        for (p in online()) {
            if (p.uniqueId != by && p.hasPermission(Permissions.MODERATION_NOTIFY.permission)) p.sendMessage(line)
        }
    }

    /** What a muted player gets instead of being heard; null when they may talk. */
    fun mutedNotice(player: Player): Component? {
        val at = now()
        return session(player.uniqueId)?.activeMute(at)?.let { texts.muted(it, at) }
    }

    /** The screen that refuses a login; null when the player is not banned. */
    fun banScreen(s: PlayerSession): Component? {
        val at = now()
        return s.activeBan(at)?.let { texts.banScreen(it, at) }
    }

    /** Disconnects a banned player: one banned while online, or between the login and the join. */
    fun enforceAtJoin(player: Player) {
        session(player.uniqueId)?.let(::banScreen)?.let { kick(player, it) }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onJoin(event: PlayerJoinEvent) {
        enforceAtJoin(event.player)
    }

    private companion object {
        const val REMEMBERED = 500
    }
}
