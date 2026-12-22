package me.hektortm.wossystems.systems.moderation

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Which vanilla commands are talking (the plugin's own /msg, /r and mail check the mute themselves). */
class MuteRulesTest {
    @Test
    fun vanillaTalk() {
        for (c in listOf(
            "/me hi", "/minecraft:me hi", "/teammsg x", "/tm x", "/minecraft:tm x", "/minecraft:tell A x", "/minecraft:msg A x",
            "/minecraft:w A x", "/ME hi", "/me",
        )) assertThat(MuteRules.isVanillaTalk(c)).`as`(c).isTrue()
        for (c in listOf("/menu", "/mail", "/bug", "/msg A x", "/tell A x", "/warp me", "/", "")) {
            assertThat(MuteRules.isVanillaTalk(c)).`as`(c).isFalse()
        }
    }
}
