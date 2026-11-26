package me.hektortm.wossystems.action

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ServerConnectActionTest {

    @Test
    fun parsesServerConnect() {
        val a = ServerConnectAction.parse("server connect Steve live")
        assertThat(a).isNotNull()
        assertThat(a!!.player).isEqualTo("Steve")
        assertThat(a.server).isEqualTo("live")
        for (s in listOf("hub", "backend", "staging", "live")) {
            assertThat(ServerConnectAction.parse("server connect @p $s")).isNotNull()
        }
        assertThat(ServerConnectAction.isServerAction("server connect @p live")).isTrue()
        assertThat(ServerConnectAction.isServerAction("serverinfo")).isFalse()
    }

    @Test
    fun rejectsUnknownServer() {
        assertThat(ServerConnectAction.parse("server connect @p lobby")).isNull()
        assertThat(ServerConnectAction.parse("server connect @p")).isNull()
        assertThat(ServerConnectAction.parse("server list @p live")).isNull()
        assertThat(ServerConnectAction.parse("server connect @p live now")).isNull()
    }
}
