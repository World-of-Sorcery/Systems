package me.hektortm.wossystems.systems.moderation

import me.hektortm.wosCore.presence.NetworkOnline
import me.hektortm.wosCore.presence.NetworkPlayer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID
import java.util.concurrent.CompletableFuture

class NetworkNamesTest {
    private var now = 0L

    @Test
    fun answersWithTheLastListAndAsksForANewOne() {
        val online = mock(NetworkOnline::class.java)
        val asked = CompletableFuture<List<NetworkPlayer>>()
        `when`(online.fetchAsync()).thenReturn(asked)
        val names = NetworkNames(online) { now }
        assertThat(names.names()).isEmpty() // never waits
        asked.complete(listOf(NetworkPlayer(UUID.randomUUID(), "Steve", "live", "", "", 0, null, null)))
        assertThat(names.names()).containsExactly("Steve")
        verify(online).fetchAsync() // every key press asks: not more than once in five seconds
        now += 5_000
        `when`(online.fetchAsync()).thenReturn(CompletableFuture.failedFuture(IllegalStateException("down")))
        names.names()
        verify(online, times(2)).fetchAsync()
        assertThat(names.names()).containsExactly("Steve")
    }

    @Test
    fun withoutTheNetworkThereAreNone() {
        assertThat(NetworkNames(null) { now }.names()).isEmpty()
    }
}
