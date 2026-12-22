package me.hektortm.wossystems.systems.moderation.filter

import me.hektortm.wosCore.api.ApiException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.logging.Logger

/** Nothing is lost while the API is away, and nothing is sent for ever. */
class OutboxTest {
    private val calls = ArrayList<Pair<String, CompletableFuture<Unit>>>()
    private val out = Outbox<String>("things", 3, Logger.getLogger("test")) { _, body -> CompletableFuture<Unit>().also { calls.add(body to it) } }
    private val a = UUID.randomUUID()
    private val b = UUID.randomUUID()

    private fun fail(call: Int, status: Int) = calls[call].second.completeExceptionally(CompletionException(ApiException(status, "x", "x")))

    private fun bodies() = calls.map { it.first }

    @Test
    fun aFailureIsSentAgainOnce() {
        out.put(a, "one")
        out.retry()
        assertThat(bodies()).containsExactly("one") // still on its way
        fail(0, 503)
        out.retry()
        assertThat(bodies()).containsExactly("one", "one")
        calls[1].second.complete(Unit)
        out.retry()
        assertThat(calls).hasSize(2)
    }

    @Test
    fun onlyTheNewestBodyIsSent() {
        out.put(a, "one")
        out.put(a, "two")
        out.put(a, "three")
        assertThat(bodies()).containsExactly("one")
        calls[0].second.complete(Unit)
        assertThat(bodies()).containsExactly("one", "three")
        calls[1].second.complete(Unit)
        out.retry()
        assertThat(calls).hasSize(2)
    }

    @Test
    fun aRefusalIsNotRepeated() {
        out.put(a, "one")
        fail(0, 400)
        out.retry()
        assertThat(calls).hasSize(1)
    }

    /** One try at a time while the API is away; the first that gets through brings the others. */
    @Test
    fun aRetryIsOneCallUntilItWorks() {
        out.put(a, "one")
        out.put(b, "two")
        fail(0, 503)
        fail(1, 503)
        out.retry()
        assertThat(bodies()).containsExactly("one", "two", "one")
        calls[2].second.complete(Unit)
        assertThat(bodies()).containsExactly("one", "two", "one", "two")
    }

    @Test
    fun theOldestGoesWhenItIsFull() {
        for (i in 1..4) out.put(UUID.randomUUID(), "$i").also { fail(i - 1, 503) }
        calls.clear()
        out.retry()
        calls.single().second.complete(Unit)
        assertThat(bodies()).startsWith("2").doesNotContain("1")
    }

    @Test
    fun aCallThatCannotStartIsKept() {
        var works = false
        val sent = ArrayList<String>()
        val box = Outbox<String>("things", 3, Logger.getLogger("test")) { _, body ->
            check(works) { "the plugin is shutting down" }
            sent.add(body)
            CompletableFuture.completedFuture(Unit)
        }
        box.put(a, "one")
        works = true
        box.retry()
        assertThat(sent).containsExactly("one")
    }
}
