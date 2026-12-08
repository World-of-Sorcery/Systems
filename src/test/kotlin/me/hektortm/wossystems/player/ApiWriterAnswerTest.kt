package me.hektortm.wossystems.player

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.database.AsyncWriteQueue
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.logging.Logger

/** [ApiWriter.post] with an answer: the answer reaches the caller; no retry. */
class ApiWriterAnswerTest {

    @Test
    fun theAnswerIsHandedBack() {
        val calls = CopyOnWriteArrayList<String>()
        val w = ApiWriter({ method, path, body, _ ->
            calls.add("$method $path $body")
            JsonParser.parseString("{\"value\":42}")
        }, LOG, FrozenPlayers(LOG))
        val got = AtomicReference<JsonElement?>()

        w.post("/v1/server/globalstats/boss_kills/delta", ApiWriter.body("delta", 1)) { got.set(it) }
        AsyncWriteQueue.barrier().get(5, TimeUnit.SECONDS)

        assertThat(calls).containsExactly("POST /v1/server/globalstats/boss_kills/delta {delta=1}")
        assertThat(got.get()!!.asJsonObject.get("value").asLong).isEqualTo(42)
    }

    @Test
    fun aTaskAfterWritesRunsOnceTheEarlierWritesAreSent() {
        val calls = CopyOnWriteArrayList<String>()
        val w = ApiWriter({ method, path, _, _ ->
            Thread.sleep(50) // a slow API: the task must still wait for this write
            calls.add("$method $path")
            null
        }, LOG, FrozenPlayers(LOG))

        w.put("/v1/players/00000000-0000-0000-0000-000000000001/timers/pk/best", ApiWriter.body("best_ms", 9000))
        w.afterWrites { calls.add("refresh") }
        AsyncWriteQueue.barrier().get(5, TimeUnit.SECONDS)

        assertThat(calls).containsExactly("PUT /v1/players/00000000-0000-0000-0000-000000000001/timers/pk/best", "refresh")
    }

    @Test
    fun aFailedDeltaIsNotRetried() {
        val calls = CopyOnWriteArrayList<String>()
        val w = ApiWriter({ method, path, _, _ ->
            calls.add("$method $path")
            throw ApiException(0, "unavailable", "timeout")
        }, LOG, FrozenPlayers(LOG))
        val got = AtomicReference<JsonElement?>()

        w.post("/v1/server/globalstats/boss_kills/delta", mapOf("delta" to 1)) { got.set(it) }
        AsyncWriteQueue.barrier().get(5, TimeUnit.SECONDS)

        assertThat(calls).hasSize(1) // a retry could count the delta twice
        assertThat(got.get()).isNull()
    }

    private companion object {
        val LOG: Logger = Logger.getLogger("ApiWriterAnswerTest")
    }
}
