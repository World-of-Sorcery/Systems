package me.hektortm.wossystems.systems.quests

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** A sequence remembers the custom items its commands hand out (taken back on cancel / fail). */
class QuestGivenTest {

    @Test
    fun remembersCgiveAndCitemGive() {
        val r = QuestRun("fry", 1, "sequence")
        QuestSteps.recordGiven(r, "cgive @p oil 2")
        QuestSteps.recordGiven(r, "/citem give @p oil")
        QuestSteps.recordGiven(r, "citem give @p pan 1")
        QuestSteps.recordGiven(r, "cgive @p {constant} 1") // unknown until it runs
        QuestSteps.recordGiven(r, "eco give @p gold 5")
        assertThat(r.given).containsEntry("oil", 3).containsEntry("pan", 1).hasSize(2)
    }
}
