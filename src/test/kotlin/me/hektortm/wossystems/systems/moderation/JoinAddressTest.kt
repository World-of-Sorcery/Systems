package me.hektortm.wossystems.systems.moderation

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.STEVE
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerJoinEvent
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CompletableFuture
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger

class JoinAddressTest {
    private val asked = ArrayList<String>()
    private val told = ArrayList<String>()
    private val logged = ArrayList<String>()
    private val log = Logger.getAnonymousLogger().also {
        it.useParentHandlers = false
        it.addHandler(object : Handler() {
            override fun publish(r: LogRecord) { logged.add(r.message) }
            override fun flush() = Unit
            override fun close() = Unit
        })
    }

    private fun join(address: InetSocketAddress?, answer: CompletableFuture<List<String>>) {
        val steve = mock(Player::class.java)
        `when`(steve.uniqueId).thenReturn(STEVE)
        `when`(steve.name).thenReturn("Steve")
        `when`(steve.address).thenReturn(address)
        val event = mock(PlayerJoinEvent::class.java)
        `when`(event.player).thenReturn(steve)
        JoinAddress({ _, ip -> asked.add(ip); answer }, { _, name, banned -> told.add("$name: $banned") }, log).onJoin(event)
    }

    private fun at(ip: String) = InetSocketAddress(InetAddress.getByName(ip), 1234)

    @Test
    fun staffAreToldAboutABannedPlayersAddress() {
        join(at("203.0.113.7"), CompletableFuture.completedFuture(listOf("Alex")))
        assertThat(asked).containsExactly("203.0.113.7")
        assertThat(told).containsExactly("Steve: [Alex]")
    }

    @Test
    fun nothingIsSaidOtherwise() {
        join(at("203.0.113.7"), CompletableFuture.completedFuture(listOf()))
        join(null, CompletableFuture.completedFuture(listOf("Alex")))
        assertThat(asked).hasSize(1)
        assertThat(told).isEmpty()
    }

    /** The log is read by more people than may see an address. */
    @Test
    fun aFailureIsLoggedWithoutTheAddress() {
        join(at("203.0.113.7"), CompletableFuture.failedFuture(ApiException(503, "down", "down")))
        assertThat(logged.single()).contains("Steve").doesNotContain("203.0.113.7")
    }
}
