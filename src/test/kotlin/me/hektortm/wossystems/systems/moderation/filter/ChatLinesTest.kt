package me.hektortm.wossystems.systems.moderation.filter

import me.hektortm.wossystems.systems.moderation.ModerationFixtures.MOD
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.NOW
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.STEVE
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** Which public lines are saved with a flag or report, and when it is sent. */
class ChatLinesTest {
    private var now: Instant = NOW
    private val sent = ArrayList<ChatCase>()
    private val lines = ChatLines({ now }, sent::add)

    private fun line(text: String, player: UUID = MOD, hit: String? = null) =
        ChatLine(UUID.randomUUID(), now, player, "Name", text, listOfNotNull(hit?.let { Hit(it, 0, 1, true) }))

    private fun say(vararg texts: Any) = texts.forEach { lines.add(line(it.toString())) }

    private fun pass(seconds: Long) {
        now = now.plusSeconds(seconds)
        lines.tick()
    }

    private fun texts() = sent.last().lines.joinToString(" ") { it.text }

    @Test
    fun tenBeforeAndFiveAfter() {
        for (i in 1..12) say(i)
        assertThat(lines.flag(line("BAD", STEVE, "bad"))).isTrue()
        assertThat(texts()).isEqualTo("3 4 5 6 7 8 9 10 11 12 BAD")
        for (i in 13..20) say(i)
        assertThat(texts()).isEqualTo("3 4 5 6 7 8 9 10 11 12 BAD 13 14 15 16 17")
        assertThat(sent).hasSize(2) // at once, and when the five are there
        pass(61)
        assertThat(sent).hasSize(2)
        assertThat(sent.map { it.key }.distinct()).hasSize(1)
        assertThat(sent.last()).matches { it.kind == CaseKind.FLAG && it.player == STEVE && it.words == setOf("bad") && it.reporter == null }
    }

    @Test
    fun oldLinesAreLeftOut() {
        say("old")
        now = now.plus(Duration.ofMinutes(10)).plusSeconds(1)
        say("new")
        lines.flag(line("BAD", STEVE, "bad"))
        assertThat(texts()).isEqualTo("new BAD")
    }

    @Test
    fun afterAMinuteItEndsWithFewerLines() {
        lines.flag(line("BAD", STEVE, "bad"))
        say("a")
        pass(59)
        assertThat(sent).hasSize(1)
        pass(1)
        assertThat(texts()).isEqualTo("BAD a")
        say("b")
        pass(60)
        assertThat(sent).hasSize(2)
    }

    @Test
    fun aFlagNobodyAnswersIsSentOnce() {
        lines.flag(line("BAD", STEVE, "bad"))
        pass(120)
        assertThat(sent).hasSize(1)
    }

    @Test
    fun aSecondFlagJoins() {
        lines.flag(line("BAD", STEVE, "bad"))
        for (i in 1..7) say(i)
        now = now.plusSeconds(30)
        assertThat(lines.flag(line("WORSE", STEVE, "worse"))).isFalse()
        for (i in 8..14) say(i)
        assertThat(sent.map { it.key }.distinct()).hasSize(1)
        assertThat(texts()).isEqualTo("BAD 1 2 3 4 5 6 7 WORSE 8 9 10 11 12")
        assertThat(sent.last().words).containsExactly("bad", "worse")
    }

    @Test
    fun aFlagAfterAMinuteIsNew() {
        lines.flag(line("BAD", STEVE, "bad"))
        now = now.plusSeconds(60)
        assertThat(lines.flag(line("AGAIN", STEVE, "bad"))).isTrue()
        assertThat(sent.map { it.key }.distinct()).hasSize(2)
    }

    @Test
    fun anotherPlayersFlagIsACaseOfItsOwn() {
        lines.flag(line("BAD", STEVE, "bad"))
        assertThat(lines.flag(line("BAD TOO", MOD, "bad"))).isTrue()
        pass(60)
        assertThat(sent.filter { it.player == STEVE }.last().lines.map { it.text }).containsExactly("BAD", "BAD TOO")
        assertThat(sent.filter { it.player == MOD }.last().lines.map { it.text }).containsExactly("BAD", "BAD TOO")
    }

    @Test
    fun aCaseHoldsAtMostAHundredLines() {
        repeat(150) { lines.flag(line("BAD", STEVE, "bad")) }
        assertThat(sent.last().lines).hasSize(100)
    }

    @Test
    fun aReportHasTheLinesAroundIt() {
        say("before")
        val by = Reporter(MOD, "Mod", "insults me")
        lines.report(STEVE, by)
        for (i in 1..6) say(i)
        assertThat(texts()).isEqualTo("before 1 2 3 4 5")
        assertThat(sent.last()).matches { it.kind == CaseKind.REPORT && it.player == STEVE && it.reporter == by && it.words.isEmpty() }
        lines.report(STEVE, by)
        assertThat(sent.map { it.key }.distinct()).hasSize(2) // the API joins them, by what it knows of all servers
    }

    @Test
    fun aLineIsCountedOnce() {
        val twice = line("x")
        lines.add(twice)
        lines.add(twice)
        lines.flag(line("BAD", STEVE, "bad"))
        assertThat(texts()).isEqualTo("x BAD")
    }
}
