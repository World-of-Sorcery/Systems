package me.hektortm.wossystems.action

import java.util.Locale
import java.util.regex.Pattern

/**
 * Splits a `send_message` text into plain text and clickable parts. A
 * clickable part is written `[text](target)`, the target being
 * `interaction:<id>`, `action:<command>` or `url:<link>`;
 * `repeat:` in front of it lets it be clicked more than once. Brackets
 * without such a target stay text. Pure: what a click does is up to the caller.
 */
object ClickableMessage {

    private val LINK: Pattern = Pattern.compile("\\[([^\\[\\]]+)]\\(\\s*(repeat:)?\\s*(interaction|action|url):([^)]*)\\)")

    enum class Kind { INTERACTION, ACTION, URL }

    /** What a click does, and whether it can be clicked again. */
    @JvmRecord
    data class Link(val kind: Kind, val target: String, val repeat: Boolean)

    /** A piece of the message: its text, and its link if it is clickable. */
    @JvmRecord
    data class Part(val text: String, val link: Link?)

    @JvmStatic
    fun hasLinks(message: String): Boolean = parse(message).any { it.link != null }

    /** The message's pieces in order; one text piece if it has no link. */
    @JvmStatic
    fun parse(message: String): List<Part> {
        val parts = ArrayList<Part>()
        val link = LINK.matcher(message)
        var from = 0
        while (link.find()) {
            val target = link.group(4).trim { it <= ' ' }
            if (target.isEmpty()) continue // "[x](action:)" stays text
            if (link.start() > from) parts.add(Part(message.substring(from, link.start()), null))
            val kind = Kind.valueOf(link.group(3).uppercase(Locale.ROOT))
            parts.add(Part(link.group(1), Link(kind, target, link.group(2) != null)))
            from = link.end()
        }
        if (from < message.length || parts.isEmpty()) parts.add(Part(message.substring(from), null))
        return parts
    }
}
