package me.hektortm.wossystems.systems.tablist

import me.hektortm.wosCore.Utils
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import org.bukkit.Bukkit
import org.bukkit.scoreboard.Scoreboard
import org.bukkit.scoreboard.Team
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
 *
 * The same team carries the player's collision rule (the region flag `player-collision`, see
 * [me.hektortm.wossystems.systems.regions.CollisionFlag]): a client works out pushing from the teams,
 * and a name can be in one team only, so a second team for it would take away the nametag.
 */
class Nametags {

    /**
     * What a team should hold: the prefix in front of the name, the name's colour, and whether the
     * player pushes and is pushed (a team rule `NEVER` turns both off for that player).
     */
    data class Tag(val prefix: Component, val color: NamedTextColor, val collides: Boolean = true) {
        companion object {
            val PLAIN = Tag(Component.empty(), NamedTextColor.WHITE)
        }
    }

    /** Player name to their LuckPerms prefix, for the players on this server. */
    private var local: Map<String, String> = mapOf()

    /** Profile names of the players shown from other servers: a plain team each. */
    private var remote: Set<String> = setOf()

    /** What each name's team should hold now, by profile name. */
    private val tags = HashMap<String, Tag>()

    /** Names of the players here who stand where collision is off; kept apart, as [setLocal] comes every 5 s. */
    private val noCollide = HashSet<String>()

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

    /**
     * Whether the player with this name pushes and is pushed by others. Their team changes at once if
     * they already have one; else it is made with this rule at the next [setLocal].
     */
    fun setCollides(name: String, collides: Boolean) {
        val changed = if (collides) noCollide.remove(name) else noCollide.add(name)
        if (!changed) return
        val tag = tags[name] ?: return
        val next = tag.copy(collides = collides)
        tags[name] = next
        for (board in boards()) apply(board, name, next)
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
        noCollide.clear()
        rebuild()
    }

    private fun rebuild() {
        val next = HashMap<String, Tag>()
        for (name in remote) next[name] = Tag.PLAIN
        local.forEach { (name, prefix) -> next[name] = tagOf(prefix, name).copy(collides = name !in noCollide) }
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
            val rule = if (tag.collides) Team.OptionStatus.ALWAYS else Team.OptionStatus.NEVER
            if (team.getOption(Team.Option.COLLISION_RULE) != rule) team.setOption(Team.Option.COLLISION_RULE, rule)
            for (entry in java.util.Set.copyOf(team.entries)) {
                if (entry != name) team.removeEntry(entry)
            }
            if (!team.hasEntry(name)) team.addEntry(name)
        }

        fun teamName(name: String): String = TEAM_PREFIX + name.lowercase(Locale.ROOT)

        /** The tag for a prefix: the same text the tab list shows ([TablistRules.listName]), split at the name. */
        fun tagOf(prefix: String?, name: String): Tag {
            if (prefix.isNullOrEmpty()) return Tag.PLAIN
            val color = colorAtEnd(Utils.parseColorCodes(TablistRules.listName(prefix, name)))
            return Tag(Utils.parseColorCodes("$prefix "), if (color == null) NamedTextColor.WHITE else NamedTextColor.nearestTo(color))
        }

        /** The colour of the last text in a component (inherited from its parents), `null` for the default. */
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
