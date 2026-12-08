package me.hektortm.wossystems.systems.chat

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Staff warnings reach staff on every server. */
class NetworkStaffAlertsTest {

    @Test
    fun remoteWarningIsShownWithItsServer() {
        val warned = ArrayList<String>()
        val alerts = NetworkStaffAlerts("live", { it.run() }, { warned.add(it) })
        alerts.handle(Envelope("hub", NetworkStaffAlerts.CHANNEL, NetworkStaffAlerts.body("Alex Tried to execute: op Alex"), null))
        assertThat(warned).containsExactly("[hub] Alex Tried to execute: op Alex")
    }

    @Test
    fun ownAndBadMessagesAreSkipped() {
        val warned = ArrayList<String>()
        val alerts = NetworkStaffAlerts("live", { it.run() }, { warned.add(it) })
        alerts.handle(Envelope("live", NetworkStaffAlerts.CHANNEL, NetworkStaffAlerts.body("own"), null))
        alerts.handle(Envelope("hub", NetworkStaffAlerts.CHANNEL, JsonObject(), null))
        assertThat(warned).isEmpty()
    }
}
