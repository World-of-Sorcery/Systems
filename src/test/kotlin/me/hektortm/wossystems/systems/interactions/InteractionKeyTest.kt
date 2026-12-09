package me.hektortm.wossystems.systems.interactions

import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** A binding key can carry the interaction whose rows are being checked (display ids are per interaction). */
class InteractionKeyTest {

    @Test
    fun forInteractionKeepsTheKey() {
        val k = InteractionKey("npc:4").forInteraction("gate")
        assertThat(k.key).isEqualTo("npc:4")
        assertThat(k.interactionId).isEqualTo("gate")
        assertThat(InteractionKey("npc:4").interactionId).isNull()
    }
}
