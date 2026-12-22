package me.hektortm.wossystems.systems.moderation.filter

import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * The last public chat lines of the network, in memory only. A flag or report takes the lines around it: up to
 * [BEFORE] before and [AFTER] after, from everyone. `send` gets the case when it begins and again when it has more.
 * Thread safe: chat and the bus are not on the main thread.
 */
class ChatLines(private val now: () -> Instant, private val send: (ChatCase) -> Unit) {

    /** A case that still takes lines, and (a flag) further flags of its player. */
    private inner class Open(val kind: CaseKind, val player: UUID, val reporter: Reporter?) {
        val key: UUID = UUID.randomUUID()
        val words = LinkedHashSet<String>()
        val lines = ArrayList<ChatLine>()
        val began: Instant = now()
        var last: Instant = began // its last flag
        var after = 0
        var unsent = false

        fun take(line: ChatLine) {
            if (lines.size >= MAX_LINES || lines.any { it.id == line.id }) return
            lines.add(line)
            unsent = true
        }

        fun send() {
            unsent = false
            send(ChatCase(key, kind, player, words.toSet(), lines.toList(), reporter))
        }
    }

    private val recent = ArrayDeque<ChatLine>()
    private val open = ArrayList<Open>()

    /** A line without a filtered word, from this server or another. */
    @Synchronized
    fun add(line: ChatLine) {
        endOld()
        remember(line)
    }

    /** A line with filtered words. False: it joined the case of the same player's flag of less than a minute ago. */
    @Synchronized
    fun flag(line: ChatLine): Boolean {
        endOld()
        val joined = open.find { it.kind == CaseKind.FLAG && it.player == line.player && now().isBefore(it.began.plus(WAIT)) }
        val case = joined ?: Open(CaseKind.FLAG, line.player, null)
        before().forEach(case::take)
        case.take(line)
        remember(line, except = case)
        line.hits.mapTo(case.words) { it.word }
        case.last = now()
        case.after = 0
        case.send()
        if (joined == null) open.add(case)
        return joined == null
    }

    @Synchronized
    fun report(player: UUID, by: Reporter) {
        endOld()
        val case = Open(CaseKind.REPORT, player, by)
        before().forEach(case::take)
        case.send()
        open.add(case)
    }

    /** Every second or so: ends the cases that waited a minute for lines. */
    @Synchronized
    fun tick() = endOld()

    private fun before(): List<ChatLine> {
        val since = now().minus(OLDEST)
        return recent.takeLast(BEFORE).filter { !it.at.isBefore(since) }
    }

    private fun remember(line: ChatLine, except: Open? = null) {
        if (recent.any { it.id == line.id }) return
        recent.addLast(line)
        if (recent.size > KEPT) recent.removeFirst()
        for (case in open) {
            if (case === except || case.after >= AFTER) continue
            case.take(line)
            if (++case.after == AFTER && case.unsent) case.send()
        }
    }

    private fun endOld() {
        val over = open.filter { !now().isBefore(it.last.plus(WAIT)) }
        open.removeAll(over)
        over.filter { it.unsent }.forEach { it.send() }
    }

    private companion object {
        const val KEPT = 50
        const val BEFORE = 10
        const val AFTER = 5
        const val MAX_LINES = 100 // what the API takes at once
        val OLDEST: Duration = Duration.ofMinutes(10)
        val WAIT: Duration = Duration.ofMinutes(1)
    }
}
