package me.hektortm.wossystems.systems.moderation

import me.hektortm.wosCore.LangManager
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What players and staff read about an entry (lang file "moderation"). Reasons are shown as they were typed. */
class ModerationTexts(private val lang: LangManager) {

    /** The disconnect screen of a banned player. */
    fun banScreen(e: ModerationEntry, now: Instant): Component {
        val ends = if (e.expiresAt == null) line("ban.permanent") else line("ban.ends").replace("%time%", PunishTime.left(e.expiresAt, now))
        return text(line("ban.screen").replace("%ends%", ends), e)
    }

    fun kickScreen(e: ModerationEntry): Component = text(line("kick.screen"), e)

    /** Why the player cannot talk, and for how long. */
    fun muted(e: ModerationEntry, now: Instant): Component =
        text(if (e.expiresAt == null) line("mute.permanent") else line("mute.timed").replace("%time%", PunishTime.left(e.expiresAt, now)), e)

    fun unmuted(): Component = LEGACY.deserialize(line("mute.lifted"))

    fun warningTitle(): Component = LEGACY.deserialize(line("warning.title"))

    fun warningButton(): Component = LEGACY.deserialize(line("warning.button"))

    fun warningBody(e: ModerationEntry): Component = text(line("warning.body").replace("%actor%", e.actorName), e)

    /** One line of /history: a revoked entry is struck through, how it stands follows. */
    fun historyLine(e: ModerationEntry, now: Instant): Component {
        val template = line("history.line").replace("%date%", DATE.format(e.createdAt)).replace("%kind%", line("history.kind.${e.kind.id}"))
        val entry = text(template.replace("%actor%", e.actorName), e)
        val shown = if (e.revokedAt == null) entry else entry.decorate(TextDecoration.STRIKETHROUGH)
        return Component.text().append(shown).append(LEGACY.deserialize(" " + state(e, now))).build()
    }

    private fun state(e: ModerationEntry, now: Instant): String = when {
        e.replacedBy != null -> line("history.replaced").replace("%new%", e.replacedBy.toString())
        e.revokedAt != null -> line("history.revoked").replace("%actor%", e.revokedByName ?: "?")
        e.kind == EntryKind.WARNING -> line(if (e.confirmedAt == null) "history.unconfirmed" else "history.confirmed")
        e.kind != EntryKind.MUTE && e.kind != EntryKind.BAN -> ""
        e.expiresAt == null -> line("history.permanent")
        e.activeAt(now) -> line("history.left").replace("%time%", PunishTime.left(e.expiresAt, now))
        else -> line("history.over")
    }

    /** The line for staff: who did what to whom; for a revoked entry who took it back. */
    fun staffLine(e: ModerationEntry): Component {
        val template = line((if (e.revokedAt == null) "staff." else "staff.revoked.") + e.kind.id)
        val length = if (e.expiresAt == null) line("staff.permanently") else line("staff.for").replace("%time%", PunishTime.left(e.expiresAt, e.createdAt))
        val who = if (e.revokedAt == null) e.actorName else e.revokedByName ?: "?"
        return text(template.replace("%length%", length).replace("%actor%", who), e)
    }

    /** The line for staff about a flag, a refused nickname, a report or a shared IP (`alert.<kind>`). */
    fun alert(kind: String, player: String, words: Collection<String>, reporter: String?): Component =
        LEGACY.deserialize(line("alert.$kind").replace("%player%", player).replace("%reporter%", reporter ?: "?"))
            .replaceText { it.matchLiteral("%words%").replacement(Component.text(words.joinToString().replace('§', '&'))) }

    private fun line(key: String): String = lang.getMessage("moderation", key)

    /**
     * The reason goes in last, as text of its own: placeholders and `&` codes in it mean nothing. Only the section
     * sign is changed (to `&`): the client would read it as a colour wherever it stands.
     */
    private fun text(template: String, e: ModerationEntry): Component =
        LEGACY.deserialize(template.replace("%player%", e.playerName).replace("%id%", e.id.toString()))
            .replaceText { it.matchLiteral("%reason%").replacement(Component.text(e.reason.replace('§', '&'))) }

    private companion object {
        val LEGACY = LegacyComponentSerializer.legacySection()
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH).withZone(ZoneOffset.UTC)
    }
}
