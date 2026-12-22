package me.hektortm.wossystems.systems.moderation.filter

import org.bukkit.entity.Player
import java.time.Instant
import java.util.UUID
import java.util.logging.Logger

/** A checked message: the [line] as it was typed, and what others may see of it. */
data class Checked(val line: ChatLine, val shown: String) {
    val censored: Boolean get() = shown != line.text
}

/**
 * Checks what players write in public, and nicknames, against the portal's word list. Nobody is punished by it: a
 * filtered word is hidden (or only flagged), staff are told, and the original is saved with the chat around it.
 * Private messages and mail never come here. Any thread.
 */
class ChatFilter(
    private val client: FilterClient, private val lines: ChatLines, private val alerts: FilterAlerts, private val send: (ChatCase) -> Unit,
    private val now: () -> Instant, private val log: Logger,
) {
    @Volatile
    private var words = WordFilter(listOf())

    /** Loads the word list; the one in use stays when the API can't be asked. */
    fun reload() {
        client.words().whenComplete { list, err ->
            if (err == null) words = WordFilter(list)
            else log.warning("[Moderation] the chat filter's words could not be loaded: ${err.cause?.message ?: err.message}")
        }
    }

    /** A public message: remembers it, and saves a flag when it has a filtered word. */
    fun check(player: Player, text: String): Checked {
        val hits = words.hits(text)
        val line = ChatLine(UUID.randomUUID(), now(), player.uniqueId, player.name, text, hits)
        if (hits.isEmpty()) lines.add(line)
        else if (lines.flag(line)) alerts.tell(CaseKind.FLAG, player.uniqueId, player.name, hits.map { it.word }.distinct())
        return Checked(line, censored(text, hits))
    }

    /** Whether a nickname has a filtered word, also one that is only flagged in chat; the attempt is saved. */
    fun refuses(player: Player, nickname: String): Boolean {
        val text = COLOURS.replace(nickname, "")
        val hits = words.hits(text)
        if (hits.isEmpty()) return false
        val found = hits.map { it.word }.toSet()
        val line = ChatLine(UUID.randomUUID(), now(), player.uniqueId, player.name, text, hits)
        send(ChatCase(UUID.randomUUID(), CaseKind.NICKNAME, player.uniqueId, found, listOf(line)))
        alerts.tell(CaseKind.NICKNAME, player.uniqueId, player.name, found)
        return true
    }

    private companion object {
        /** Colour codes: `&c`, `§c`, `#ff0000`. */
        val COLOURS = Regex("[&§]?#[0-9a-fA-F]{6}|[&§][0-9a-fk-orxA-FK-ORX]")
    }
}
