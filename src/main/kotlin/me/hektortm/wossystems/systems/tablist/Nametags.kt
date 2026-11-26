package me.hektortm.wossystems.systems.tablist

import me.hektortm.wosCore.Utils
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import org.bukkit.Bukkit
import org.bukkit.scoreboard.Scoreboard
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale

/**
 * The nametag above each player's head, like their name in the tab list: their LuckPerms prefix, then
 * their name in the colour it has there. A scoreboard team per name holds it (a nametag only takes a
 * team's prefix and colour). The team colour is one of the 16 chat colours, so a hex name colour is
 * shown as the nearest of them, and bold or italic do not carry over to the name.
 *
 * The teams are named `wos_<name in lower case>`: a 1.21.2+ client sorts equal tab list places
 * by team name before the name, so this keeps the alphabetical order. For the same reason the players
 * on other servers ([NetworkTablist]) get a team without a prefix.
 *
 * The teams live on the main scoreboard and on every scoreboard a player here looks at (the quest
 * tracker gives players their own). Main thread only.
 */
class Nametags {

    /** What a team should hold: the prefix in front of the name and the name's colour. */
    @JvmRecord
    data class Tag(val prefix: Component, val color: NamedTextColor) {
        companion object {
            @JvmField
            val PLAIN = Tag(Component.empty(), NamedTextColor.WHITE)
        }
    }

    /** Player name to their LuckPerms prefix, for the players on this server. */
    private var local: Map<String, String> = mapOf()

    /** Profile names of the players shown from other servers: a plain team each. */
    private var remote: Set<String> = setOf()

    /** What each name's team should hold now, by profile name. */
    private val tags = HashMap<String, Tag>()

    /** The players on this server and their prefixes (all of them, each time). */
    fun setLocal(prefixes: Map<String, String>) {
        // Called every 5 s: unchanged, nothing to do (a new scoreboard gets the tags through applyTo)
        if (prefixes == local) return
        local = java.util.Map.copyOf(prefixes)
        rebuild()
    }

    /** The profile names of the players shown from other servers (all of them, each time). */
    fun setRemote(names: Set<String>) {
        if (names == remote) return
        remote = java.util.Set.copyOf(names)
        rebuild()
    }

    /** Puts every team on a scoreboard just made for a player, so their view has the tags at once. */
    fun applyTo(board: Scoreboard) {
        val wanted = HashMap<String, Tag>()
        tags.forEach { (name, tag) -> wanted[teamName(name)] = tag }
        for (team in java.util.Set.copyOf(board.teams)) {
            if (team.name.startsWith(TEAM_PREFIX) && !wanted.containsKey(team.name)) team.unregister()
        }
        tags.forEach { (name, tag) -> apply(board, name, tag) }
    }

    /** Takes every team away again (at disable: teams on the main scoreboard are saved with the world). */
    fun clear() {
        local = mapOf()
        remote = setOf()
        rebuild()
    }

    private fun rebuild() {
        val next = HashMap<String, Tag>()
        for (name in remote) next[name] = Tag.PLAIN
        local.forEach { (name, prefix) -> next[name] = tagOf(prefix, name) }
        tags.clear()
        tags.putAll(next)
        for (board in boards()) applyTo(board)
    }

    companion object {
        const val TEAM_PREFIX = "wos_"

        /** The main scoreboard and every other one a player here looks at, each once. */
        private fun boards(): Set<Scoreboard> {
            val out: MutableSet<Scoreboard> = Collections.newSetFromMap(IdentityHashMap())
            out.add(Bukkit.getScoreboardManager().mainScoreboard)
            for (p in Bukkit.getOnlinePlayers()) out.add(p.scoreboard)
            return out
        }

        // A setter sends a packet to everyone even when nothing changed, so only what differs is set.
        private fun apply(board: Scoreboard, name: String, tag: Tag) {
            val teamName = teamName(name)
            val team = board.getTeam(teamName) ?: board.registerNewTeam(teamName)
            if (tag.prefix != team.prefix()) team.prefix(tag.prefix)
            if (!team.hasColor() || tag.color != team.color()) team.color(tag.color)
            for (entry in java.util.Set.copyOf(team.entries)) {
                if (entry != name) team.removeEntry(entry)
            }
            if (!team.hasEntry(name)) team.addEntry(name)
        }

        @JvmStatic
        fun teamName(name: String): String = TEAM_PREFIX + name.lowercase(Locale.ROOT)

        /** The tag for a prefix: the same text the tab list shows ([TablistRules.listName]), split at the name. */
        @JvmStatic
        fun tagOf(prefix: String?, name: String): Tag {
            if (prefix.isNullOrEmpty()) return Tag.PLAIN
            val color = colorAtEnd(Utils.parseColorCodes(TablistRules.listName(prefix, name)))
            return Tag(Utils.parseColorCodes("$prefix "), if (color == null) NamedTextColor.WHITE else NamedTextColor.nearestTo(color))
        }

        /** The colour of the last text in a component (inherited from its parents), `null` for the default. */
        @JvmStatic
        fun colorAtEnd(component: Component): TextColor? {
            val last = arrayOfNulls<TextColor>(1)
            walk(component, null, last)
            return last[0]
        }

        private fun walk(c: Component, inherited: TextColor?, last: Array<TextColor?>) {
            val color = c.color() ?: inherited
            if (c !is TextComponent || c.content().isNotEmpty()) {
                last[0] = color
            }
            for (child in c.children()) walk(child, color, last)
        }
    }
}
