package me.hektortm.wossystems.systems.interactions

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** When a shown hologram set must be spawned again. */
class HologramFingerprintTest {

    /** I2: an NPC look that changes the NPC's height moves its holograms (they sit on top of it). */
    @Test
    fun npcHeightIsPartOfTheStructure() {
        val standing = hologramStructFingerprint(listOf(1, 2), npc = true, height = 1.95)
        assertThat(hologramStructFingerprint(listOf(1, 2), npc = true, height = 3.9)).isNotEqualTo(standing)
        assertThat(hologramStructFingerprint(listOf(1, 2), npc = true, height = 1.9500001)).isEqualTo(standing)
        assertThat(hologramStructFingerprint(listOf(1, 3), npc = true, height = 1.95)).isNotEqualTo(standing)
    }

    @Test
    fun blockHologramsIgnoreHeight() {
        assertThat(hologramStructFingerprint(listOf(1), npc = false, height = 0.0))
            .isEqualTo(hologramStructFingerprint(listOf(1), npc = false, height = 2.0))
    }
}
