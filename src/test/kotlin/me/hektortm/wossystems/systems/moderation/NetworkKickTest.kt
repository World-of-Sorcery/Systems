package me.hektortm.wossystems.systems.moderation

import io.papermc.paper.configuration.ServerConfiguration
import net.kyori.adventure.text.Component
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Server
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitScheduler
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.io.ByteArrayInputStream
import java.io.DataInputStream

/** Behind the proxy a kick must leave the network, not fall back to the hub. */
class NetworkKickTest {
    private val text = Component.text("Bye")
    private val plugin = mock(Plugin::class.java)
    private val player = mock(Player::class.java)
    private val scheduler = mock(BukkitScheduler::class.java)
    private val config = mock(ServerConfiguration::class.java)

    @BeforeEach
    fun server() {
        val server = mock(Server::class.java)
        `when`(plugin.server).thenReturn(server)
        `when`(server.serverConfig).thenReturn(config)
        `when`(config.isProxyEnabled).thenReturn(true)
        `when`(server.scheduler).thenReturn(scheduler)
        `when`(player.name).thenReturn("Steve")
    }

    private fun afterTwoSeconds(): Runnable {
        val task = ArgumentCaptor.forClass(Runnable::class.java)
        verify(scheduler).runTaskLater(eq(plugin), task.capture(), eq(40L))
        return task.value
    }

    @Test
    fun theMessageIsBungeesKickPlayer() {
        DataInputStream(ByteArrayInputStream(NetworkKick.message("Steve", "x"))).use {
            assertThat(listOf(it.readUTF(), it.readUTF(), it.readUTF())).containsExactly("KickPlayer", "Steve", "x")
            assertThat(it.available()).isZero()
        }
    }

    @Test
    fun withoutAProxyItKicksAtOnce() {
        `when`(config.isProxyEnabled).thenReturn(false)
        NetworkKick.kick(plugin, player, text)
        verify(player).kick(text)
        verify(player, never()).sendPluginMessage(any(), any(), any())
    }

    @Test
    fun behindTheProxyItAsksTheProxy() {
        NetworkKick.kick(plugin, player, text)
        verify(player).sendPluginMessage(plugin, "BungeeCord", NetworkKick.message("Steve", "Bye"))
        verify(player, never()).kick(any(Component::class.java))
        `when`(player.isOnline).thenReturn(false)
        afterTwoSeconds().run()
        verify(player, never()).kick(any(Component::class.java))
    }

    @Test
    fun aProxyThatDoesNothingIsMadeUpFor() {
        NetworkKick.kick(plugin, player, text)
        `when`(player.isOnline).thenReturn(true)
        afterTwoSeconds().run()
        verify(player).kick(text)
    }
}
