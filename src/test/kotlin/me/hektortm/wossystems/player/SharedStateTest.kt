package me.hektortm.wossystems.player

import com.google.gson.JsonParser
import me.hektortm.wossystems.database.AsyncWriteQueue
import me.hektortm.wossystems.util.IdRules.Period
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.logging.Logger

class SharedStateTest {
    private val log = Logger.getLogger("SharedStateTest")
    private val calls = CopyOnWriteArrayList<String>()
    private val told = CopyOnWriteArrayList<String>()
    private var stored = """{"stats":[],"unlockables":[],"cooldowns":[]}"""
    private var answer = "{}"
    private var onRead = {}
    private val writer = ApiWriter({ method, path, body, _ -> calls.add("$method $path ${body ?: ""}".trim()); JsonParser.parseString(answer) }, log, FrozenPlayers(log))
    private val shared = SharedState({ onRead(); JsonParser.parseString(stored).asJsonObject }, writer, log).also {
        it.onStat = { id, value -> told.add("$id=$value") }
        it.onUnlock = { id -> told.add(id) }
    }

    private fun written() = AsyncWriteQueue.barrier().get(5, TimeUnit.SECONDS)

    @Test
    fun loadsWhatTheRealmHolds() {
        stored = """{"stats":[{"stat_id":"global_fish","value":5}],"unlockables":["global_gate"],
            "cooldowns":[{"cooldown_id":"global_boss","interaction_key":"","started_at":"2026-01-01T10:00:00Z"},
                {"cooldown_id":"global_lever","interaction_key":"world,1,2,3","started_at":"2026-01-01T11:00:00Z"}]}"""
        shared.load()
        assertThat(shared.stat("global_fish")).isEqualTo(5)
        assertThat(shared.stat("global_other")).isZero()
        assertThat(shared.unlocked("global_gate")).isTrue()
        assertThat(shared.cooldown("global_boss")).isEqualTo(Instant.parse("2026-01-01T10:00:00Z"))
        assertThat(shared.cooldown(PlayerSession.localCooldownKey("global_lever", "world,1,2,3"))).isNotNull()
        assertThat(told).containsExactly("global_fish=5", "global_gate")

        stored = """{"stats":[],"unlockables":[],"cooldowns":[]}"""
        shared.refresh()
        written()
        assertThat(shared.stat("global_fish")).isZero()
        assertThat(shared.unlocked("global_gate")).isFalse()
        assertThat(shared.cooldown("global_boss")).isNull()
    }

    @Test
    fun givingAddsAndTakesOverTheRealmsValue() {
        answer = """{"value":12}""" // the other server gave 10 meanwhile
        shared.addStat("global_fish", 2, 2, null)
        written()
        assertThat(calls).containsExactly("POST /v1/server/shared/stats/global_fish/delta {delta=2}")
        assertThat(shared.stat("global_fish")).isEqualTo(12)
        assertThat(told).containsExactly("global_fish=2", "global_fish=12")
    }

    @Test
    fun aPlayersPointsAreSentAsTheirs() {
        shared.addStat("global_fish", 2, 2, STEVE)
        written()
        assertThat(calls).containsExactly("POST /v1/server/shared/stats/global_fish/delta {delta=2, by=$STEVE}")
    }

    @Test
    fun anEndedLeaderboardClearsTheCopyOnly() {
        shared.setStat("global_fish", 4)
        shared.forgetStat("global_fish")
        written()
        assertThat(shared.stat("global_fish")).isZero()
        assertThat(calls).hasSize(1) // the set: the API has cleared its side itself
    }

    @Test
    fun aReadNeverUndoesANewerChange() {
        onRead = { shared.unlock("global_gate") } // given while the old state was on its way
        shared.load()
        assertThat(shared.unlocked("global_gate")).isTrue()
    }

    @Test
    fun aCooldownEndsOnce() {
        shared.startCooldown("global_boss", null)
        val start = shared.cooldown("global_boss")!!
        assertThat(shared.expire { _, _ -> 1 }).isEmpty()
        assertThat(shared.expire { _, _ -> 0 }).containsExactly("global_boss")
        assertThat(shared.expire { _, _ -> 0 }).isEmpty()
        written()
        assertThat(calls.last()).isEqualTo("DELETE /v1/server/shared/cooldowns/global_boss?key=&started_at=" + ApiWriter.seg(start))
    }

    @Test
    fun aCooldownAtABlockEndsWithItsId() {
        shared.startCooldown("global_boss", "world,1,2,3")
        assertThat(shared.expire { _, _ -> -31 }).containsExactly("global_boss")
        assertThat(shared.cooldown(PlayerSession.localCooldownKey("global_boss", "world,1,2,3"))).isNull()
    }

    @Test
    fun aResetClearsItsPeriodOnly() {
        shared.setStat("global_weekly_fish", 3)
        shared.setStat("global_fish", 4)
        shared.unlock("daily_global_gate")
        shared.clear(setOf(Period.WEEKLY, Period.DAILY))
        assertThat(shared.stat("global_weekly_fish")).isZero()
        assertThat(shared.stat("global_fish")).isEqualTo(4)
        assertThat(shared.unlocked("daily_global_gate")).isFalse()
    }

    private companion object {
        val STEVE: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555")
    }
}
