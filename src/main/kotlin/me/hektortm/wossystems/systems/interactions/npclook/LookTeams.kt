package me.hektortm.wossystems.systems.interactions.npclook

import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.CollisionRule
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.NameTagVisibility
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.OptionData
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.ScoreBoardTeamInfo
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.TeamMode
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player
import org.bukkit.scoreboard.Team

/**
 * The client-side scoreboard team that gives a disguised NPC its glow colour, one per entity
 * id. A client keeps an entry in one team only: joining ours takes it out of the team it was
 * in (Citizens', for a player NPC), so [restore] puts it back when ours goes.
 */
object LookTeams {

    fun name(entityId: Int): String = "wnl$entityId"

    /** [color]: the glow colour's name; null (a player shape's name rule only) is white. */
    fun create(name: String, color: String?, nameTag: NameTagVisibility, entry: String): WrapperPlayServerTeams {
        val info = ScoreBoardTeamInfo(
            Component.empty(), null, null, nameTag, CollisionRule.NEVER,
            color?.let { NamedTextColor.NAMES.value(it) } ?: NamedTextColor.WHITE, OptionData.NONE,
        )
        return WrapperPlayServerTeams(name, TeamMode.CREATE, info, entry)
    }

    fun remove(name: String): WrapperPlayServerTeams =
        WrapperPlayServerTeams(name, TeamMode.REMOVE, null as ScoreBoardTeamInfo?)

    /** The packet that puts [entry] back into the team the viewer's scoreboard has it in, or null. */
    fun restore(viewer: Player, entry: String): WrapperPlayServerTeams? {
        val team = viewer.scoreboard.getEntryTeam(entry) ?: return null
        return WrapperPlayServerTeams(team.name, TeamMode.ADD_ENTITIES, null as ScoreBoardTeamInfo?, entry)
    }

    /** How the viewer's own scoreboard shows [entry]'s name tag (always, when it is in no team). */
    fun nameTag(viewer: Player, entry: String): NameTagVisibility =
        when (viewer.scoreboard.getEntryTeam(entry)?.getOption(Team.Option.NAME_TAG_VISIBILITY)) {
            Team.OptionStatus.NEVER -> NameTagVisibility.NEVER
            Team.OptionStatus.FOR_OTHER_TEAMS -> NameTagVisibility.HIDE_FOR_OTHER_TEAMS
            Team.OptionStatus.FOR_OWN_TEAM -> NameTagVisibility.HIDE_FOR_OWN_TEAM
            else -> NameTagVisibility.ALWAYS
        }
}
