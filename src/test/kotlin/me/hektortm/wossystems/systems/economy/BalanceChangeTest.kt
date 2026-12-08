package me.hektortm.wossystems.systems.economy

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicLong

/** A balance change reads and writes the cached balance in one step. */
class BalanceChangeTest {

    @Test
    fun givesFromTwoThreadsAreAllCounted() {
        val balances = ConcurrentHashMap<String, Long>()
        val deltas = AtomicLong()
        val start = CountDownLatch(1)
        val threads = List(2) {
            Thread {
                start.await()
                repeat(5_000) {
                    val change = EconomyDAO.changeBalance(balances, "gold") { it + 1 }
                    deltas.addAndGet(change.delta)
                }
            }
        }
        threads.forEach { it.start() }
        start.countDown()
        threads.forEach { it.join(10_000) }

        assertThat(balances["gold"]).isEqualTo(10_000L)
        assertThat(deltas.get()).isEqualTo(10_000L) // every change reported what it really added
    }

    @Test
    fun theChangeTellsTheOldAndNewBalance() {
        val balances = ConcurrentHashMap(mapOf("gold" to 30L))
        val change = EconomyDAO.changeBalance(balances, "gold") { maxOf(0, it - 50) }
        assertThat(change.previous).isEqualTo(30)
        assertThat(change.current).isEqualTo(0)
        assertThat(change.delta).isEqualTo(-30)
        assertThat(balances["gold"]).isEqualTo(0L)
    }

    @Test
    fun aMissingBalanceStartsAtZero() {
        val balances = ConcurrentHashMap<String, Long>()
        val change = EconomyDAO.changeBalance(balances, "gems") { it + 7 }
        assertThat(change.previous).isZero()
        assertThat(change.current).isEqualTo(7)
    }
}
