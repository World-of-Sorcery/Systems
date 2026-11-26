package me.hektortm.wossystems.systems.help

import java.util.Locale

/**
 * The server-free rules of `/woshelp`: how a command is written in the list, which
 * commands a search word keeps, and how the list is cut into pages.
 */
object HelpPages {

    /** Commands shown on one page. */
    const val PAGE_SIZE = 8

    /** Console-only commands (no permission node): left out of a player's list. */
    @JvmField
    val CONSOLE_ONLY: Set<String> = setOf("wos")

    /** Whether a player's list shows the command (console-only ones are left out). */
    @JvmStatic
    fun shownToPlayers(name: String): Boolean = !CONSOLE_ONLY.contains(name.lowercase(Locale.ROOT))

    /** One command of the list. */
    @JvmRecord
    data class Entry(val plugin: String, val name: String, val usage: String, val description: String, val aliases: List<String>)

    /** One page of the list. */
    @JvmRecord
    data class Page(val number: Int, val pages: Int, val entries: List<Entry>)

    /**
     * How a command is written: the first line of the usage from `plugin.yml` with
     * `<command>` filled in, or just `/name` when there is none.
     */
    @JvmStatic
    fun usage(name: String, rawUsage: String?): String {
        var usage = rawUsage?.trim() ?: ""
        val lineEnd = usage.indexOf('\n')
        if (lineEnd >= 0) {
            usage = usage.substring(0, lineEnd).trim()
        }
        if (usage.isEmpty()) {
            return "/$name"
        }
        usage = usage.replace("<command>", name)
        return if (usage.startsWith("/")) usage else "/$usage"
    }

    /** Sorted by plugin, then by command name. */
    @JvmStatic
    fun sorted(entries: List<Entry>): List<Entry> =
        entries.sortedWith(compareBy<Entry> { it.plugin.lowercase(Locale.ROOT) }.thenBy { it.name.lowercase(Locale.ROOT) })

    /** The entries whose plugin, name, alias or description holds the word (any case). */
    @JvmStatic
    fun matching(entries: List<Entry>, word: String): List<Entry> {
        val needle = word.lowercase(Locale.ROOT)
        return entries.filter { holds(it, needle) }
    }

    private fun holds(entry: Entry, needle: String): Boolean {
        if (entry.plugin.lowercase(Locale.ROOT).contains(needle)) return true
        if (entry.name.lowercase(Locale.ROOT).contains(needle)) return true
        if (entry.description.lowercase(Locale.ROOT).contains(needle)) return true
        return entry.aliases.any { it.lowercase(Locale.ROOT).contains(needle) }
    }

    /** The page with that number; a number outside the list gives the first or the last page. */
    @JvmStatic
    fun page(entries: List<Entry>, number: Int): Page {
        val pages = maxOf(1, (entries.size + PAGE_SIZE - 1) / PAGE_SIZE)
        val shown = minOf(maxOf(number, 1), pages)
        val from = (shown - 1) * PAGE_SIZE
        val to = minOf(from + PAGE_SIZE, entries.size)
        return Page(shown, pages, entries.subList(from, to))
    }
}
