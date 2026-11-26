package me.hektortm.wossystems.player

/** Waits between lease tries ([Handoff.acquire]); tests advance a fake clock instead. */
fun interface Sleeper {
    @Throws(InterruptedException::class)
    fun sleep(millis: Long)
}

/** Runs a task later (the reclaim tries of [Handoff]); production uses the worker pool. */
fun interface ReclaimScheduler {
    fun schedule(task: Runnable, delayMs: Long)
}
