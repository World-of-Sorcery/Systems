package me.hektortm.wossystems.database

import me.hektortm.wosCore.discord.DiscordLog
import me.hektortm.wosCore.discord.DiscordLogger
import me.hektortm.wossystems.WoSSystems
import org.bukkit.plugin.java.JavaPlugin
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.logging.Level

/**
 * The one thread every write to wos-api runs on, so a player's writes reach the API in the
 * order they were made (no stale overwrite from two writes racing).
 *
 * Usage: `AsyncWriteQueue.submit { writer.put(...) }`.
 */
object AsyncWriteQueue {

    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "wos-db-writer").apply { isDaemon = false } // keep the JVM alive until pending writes finish
    }

    /** Queues [task]; a failure is reported to Discord. */
    fun submit(task: () -> Unit) {
        executor.submit {
            try {
                task()
            } catch (e: Exception) {
                DiscordLogger.log(DiscordLog(Level.SEVERE, plugin(), "AWQ:001", "Async DB write failed: ", e))
            }
        }
    }

    /**
     * Completes when every write queued before this call has finished (the marker runs on the
     * same single thread, so it runs after them). Used by the session hand-off: a player's
     * lease is released only after their last write reached the API. After [shutdown]
     * (which already waited for the queue) it completes at once.
     */
    fun barrier(): CompletableFuture<Void> {
        val done = CompletableFuture<Void>()
        try {
            executor.execute { done.complete(null) }
        } catch (e: RejectedExecutionException) {
            done.complete(null)
        }
        return done
    }

    /**
     * Call on server shutdown. Waits up to 15 seconds for pending writes to finish
     * before giving up, so no data is silently lost on a clean stop.
     */
    fun shutdown() {
        executor.shutdown()
        try {
            if (!executor.awaitTermination(15, TimeUnit.SECONDS)) {
                plugin().logger.warning("[AsyncWriteQueue] Timed out waiting for pending writes — some data may not have been saved.")
                executor.shutdownNow()
            }
        } catch (e: InterruptedException) {
            executor.shutdownNow()
            Thread.currentThread().interrupt()
        }
    }

    private fun plugin(): WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
}
