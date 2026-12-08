package me.hektortm.wossystems.systems.chat

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.PlayerSessions
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID
import java.util.logging.Logger

/** Nickname requests are answered from what the manager loaded, not by asking wos-api on the main thread. */
class NicknameManagerTest {
    private val api = mock(WosApi::class.java)
    private val writer = mock(ApiWriter::class.java)

    private fun manager(): NicknameManager {
        val requests = JsonArray()
        val row = JsonObject()
        row.addProperty("uuid", ALEX.toString())
        row.addProperty("nickname", "Merlin")
        requests.add(row)
        `when`(api.getJson("/v1/server/nick-requests")).thenReturn(requests)
        `when`(api.getJson("/v1/server/reserved-nicks")).thenReturn(JsonArray())
        val dao = NicknameDAO(ApiServices(api, mock(ContentRegistry::class.java), mock(PlayerSessions::class.java), writer, Logger.getAnonymousLogger()))
        val hub = mock(DAOHub::class.java)
        `when`(hub.nicknameDAO).thenReturn(dao)
        return NicknameManager(hub)
    }

    @Test
    fun approvingAnswersFromTheLoadedRequests() {
        val manager = manager()
        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<Any> { Bukkit.getLogger() }.thenReturn(Logger.getAnonymousLogger())
            bukkit.`when`<Any> { Bukkit.getOfflinePlayer(ALEX) }.thenReturn(mock(OfflinePlayer::class.java))
            manager.approveNicknameChange(ALEX)
        }
        verify(api, times(2)).getJson(anyString()) // the two lists at start, nothing more
        verify(writer).put("/v1/players/$ALEX/nickname", ApiWriter.body("nickname", "Merlin"))
        verify(writer).delete("/v1/server/nick-requests/$ALEX")
        assertNoRequest(manager)
    }

    @Test
    fun approvingWithoutARequestDoesNothing() {
        val manager = manager()
        val other = UUID.fromString("28c63f65-52cc-47f0-8246-b16f2176da23")
        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<Any> { Bukkit.getLogger() }.thenReturn(Logger.getAnonymousLogger())
            bukkit.`when`<Any> { Bukkit.getOfflinePlayer(other) }.thenReturn(mock(OfflinePlayer::class.java))
            manager.approveNicknameChange(other)
        }
        verify(api, times(2)).getJson(anyString())
        verify(writer, never()).put(anyString(), any())
    }

    private fun assertNoRequest(manager: NicknameManager) {
        org.assertj.core.api.Assertions.assertThat(manager.getNickRequests()).doesNotContainKey(ALEX)
    }

    private companion object {
        val ALEX: UUID = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")
    }
}
