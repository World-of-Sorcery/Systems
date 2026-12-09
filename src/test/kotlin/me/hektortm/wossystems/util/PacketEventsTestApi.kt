package me.hektortm.wossystems.util

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.PacketEventsAPI
import com.github.retrooper.packetevents.manager.server.ServerManager
import com.github.retrooper.packetevents.manager.server.ServerVersion
import com.github.retrooper.packetevents.settings.PacketEventsSettings
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * PacketEvents' registries (entity data types, villager types …) read their mapping files
 * through the loaded API. Unit tests have no server: this installs a stand-in API whose
 * settings are the real defaults, so those files load from the PacketEvents jar, and whose
 * server says 1.21.8 (packet wrappers ask for the version). PacketEvents item stacks still need a
 * real netty buffer: tests build Equipment with a null item instead.
 */
object PacketEventsTestApi {
    @Synchronized
    fun install() {
        if (PacketEvents.getAPI() != null) return
        val api = mock(PacketEventsAPI::class.java)
        `when`(api.settings).thenReturn(PacketEventsSettings())
        val server = mock(ServerManager::class.java)
        `when`(server.version).thenReturn(ServerVersion.V_1_21_8)
        `when`(api.serverManager).thenReturn(server)
        PacketEvents.setAPI(api)
    }
}
