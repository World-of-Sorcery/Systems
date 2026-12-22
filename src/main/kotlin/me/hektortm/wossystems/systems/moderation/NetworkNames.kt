package me.hektortm.wossystems.systems.moderation

import me.hektortm.wosCore.presence.NetworkOnline

/** The names of everyone online on the network, for tab completion: the last known list, never a wait. */
class NetworkNames(private val online: NetworkOnline?, private val clock: () -> Long = System::currentTimeMillis) {

    @Volatile
    private var last: List<String> = listOf()
    private var askedAt: Long? = null

    /** Main thread. Asks for a new list in the background, at most every five seconds. */
    fun names(): List<String> {
        val now = clock()
        if (online != null && askedAt.let { it == null || now - it >= MAX_AGE_MS }) {
            askedAt = now
            online.fetchAsync().thenAccept { list -> last = list.map { it.username() } }
        }
        return last
    }

    private companion object {
        const val MAX_AGE_MS = 5_000L
    }
}
