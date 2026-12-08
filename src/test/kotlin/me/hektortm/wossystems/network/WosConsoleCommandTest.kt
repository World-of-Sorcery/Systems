package me.hektortm.wossystems.network

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.command.RemoteConsoleCommandSender
import org.bukkit.entity.Player
import org.bukkit.permissions.PermissionDefault
import org.bukkit.plugin.PluginDescriptionFile
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/** `wos sendall <server>`: console only, one of the network's servers. */
class WosConsoleCommandTest {

    @Test
    fun sendAllTakesANetworkServer() {
        assertThat(WosConsoleCommand.sendAllTarget(arrayOf("sendall", "hub"))).isEqualTo("hub")
        assertThat(WosConsoleCommand.sendAllTarget(arrayOf("SENDALL", "Live"))).isEqualTo("live")
        for (s in listOf("hub", "backend", "staging", "live")) {
            assertThat(WosConsoleCommand.sendAllTarget(arrayOf("sendall", s))).isEqualTo(s)
        }
    }

    @Test
    fun sendAllRefusesBadArguments() {
        assertThat(WosConsoleCommand.sendAllTarget(arrayOf())).isNull()
        assertThat(WosConsoleCommand.sendAllTarget(arrayOf("sendall"))).isNull()
        assertThat(WosConsoleCommand.sendAllTarget(arrayOf("sendall", "lobby"))).isNull()
        assertThat(WosConsoleCommand.sendAllTarget(arrayOf("send", "hub"))).isNull()
        assertThat(WosConsoleCommand.sendAllTarget(arrayOf("sendall", "hub", "now"))).isNull()
    }

    @Test
    fun onlyTheConsoleMayRunIt() {
        assertThat(WosConsoleCommand.isConsole(mock(ConsoleCommandSender::class.java))).isTrue()
        assertThat(WosConsoleCommand.isConsole(mock(RemoteConsoleCommandSender::class.java))).isTrue()
        assertThat(WosConsoleCommand.isConsole(mock(Player::class.java))).isFalse()
        // An op, or a player granted every node (wos.console too), is still refused.
        val op = mock(Player::class.java)
        `when`(op.isOp).thenReturn(true)
        `when`(op.hasPermission(anyString())).thenReturn(true)
        assertThat(WosConsoleCommand.isConsole(op)).isFalse()
    }

    @Test
    fun declaredWithANodeNobodyHas() {
        val d = javaClass.classLoader.getResourceAsStream("plugin.yml")!!.use {
            PluginDescriptionFile(InputStreamReader(it, StandardCharsets.UTF_8))
        }
        val wos = d.commands["wos"]
        assertThat(wos).isNotNull()
        assertThat(wos!!["permission"]).isEqualTo("wos.console")
        assertThat(d.permissions.single { it.name == "wos.console" }.default).isEqualTo(PermissionDefault.FALSE)
    }
}
