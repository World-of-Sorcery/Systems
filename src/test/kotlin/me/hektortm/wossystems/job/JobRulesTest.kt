package me.hektortm.wossystems.job

import me.hektortm.wosCore.server.ServerIdentity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class JobRulesTest {

    @Test
    fun liveRuns() {
        assertThat(JobRules.runsScheduled(ServerIdentity("live", "live"))).isTrue()
    }

    @Test
    fun stagingRuns() {
        assertThat(JobRules.runsScheduled(ServerIdentity("staging", "staging"))).isTrue()
    }

    @Test
    fun hubDoesNot() {
        assertThat(JobRules.runsScheduled(ServerIdentity("hub", "hub"))).isFalse()
    }

    @Test
    fun backendDoesNot() {
        assertThat(JobRules.runsScheduled(ServerIdentity("backend", "backend"))).isFalse()
    }

    @Test
    fun unconfiguredLegacyRuns() {
        val legacy = ServerIdentity.defaults()
        assertThat(legacy.configured()).isFalse()
        assertThat(JobRules.runsScheduled(legacy)).isTrue()
    }
}
