package me.hektortm.wossystems.systems.moderation.filter

import java.time.Instant
import java.util.Locale
import java.util.UUID

/** A public chat line as it was typed; [hits]: the filtered words in it. */
data class ChatLine(val id: UUID, val at: Instant, val player: UUID, val name: String, val text: String, val hits: List<Hit> = listOf())

/** What a case is; [id] is its name in the API. */
enum class CaseKind {
    FLAG, NICKNAME, REPORT;

    val id: String = name.lowercase(Locale.ROOT)
}

/** Who reported and why. */
data class Reporter(val uuid: UUID, val name: String, val reason: String)

/** Something for staff to look at, as it is now: it is sent again under its [key] when more lines arrive. */
data class ChatCase(val key: UUID, val kind: CaseKind, val player: UUID, val words: Set<String>, val lines: List<ChatLine>, val reporter: Reporter? = null)

/** A /msg from one player to another. */
data class PrivateMessage(val from: UUID, val fromName: String, val to: UUID, val toName: String, val text: String, val sentAt: Instant)
