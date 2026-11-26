package me.hektortm.wossystems.systems.tablist

import me.hektortm.wosCore.presence.NetworkPlayer
import java.util.UUID

/**
 * Which fake tab list entries show the players on the other servers: who is wanted, what changed
 * against what is shown, and when to give up on a list that does not come. No Bukkit, no packets.
 */
object TablistRules {
    /** After this many refreshes in a row that failed, the fake entries are removed. */
    const val MAX_FAILURES = 3

    /**
     * A fake entry: the player's plain name (the profile name), the text shown in the list (colour
     * codes, as a LuckPerms prefix has them), its place in the list (the weight of their heaviest
     * LuckPerms group: the higher, the further up) and their skin (`null` when their server sent none).
     */
    @JvmRecord
    data class Entry(val name: String, val text: String, val order: Int, val skinValue: String?, val skinSignature: String?) {
        constructor(name: String, text: String) : this(name, text, 0, null, null)

        fun sameSkin(other: Entry): Boolean = skinValue == other.skinValue && skinSignature == other.skinSignature
    }

    /** A name in the tab list: the prefix's display, a space, the name; just the name without a prefix. */
    @JvmStatic
    fun listName(prefix: String?, name: String): String = if (prefix.isNullOrEmpty()) name else "$prefix $name"

    /**
     * The text of a fake entry: shown like a player on this server (their LuckPerms prefix and name), and
     * only a player on a hub gets a grey " · Hub" after it.
     */
    @JvmStatic
    fun displayName(prefix: String?, name: String, onHub: Boolean): String = listName(prefix, name) + if (onHub) " &7· Hub" else ""

    /**
     * Uuid to entry for everyone the list has on another server. Players on this server are left
     * out (`selfId`), and so is anyone listed for real here (`localUuids`): the list can be
     * a moment behind a player who just arrived, and they must not appear twice.
     */
    @JvmStatic
    fun wanted(network: List<NetworkPlayer>, selfId: String, localUuids: Set<UUID>): MutableMap<UUID, Entry> {
        val out = LinkedHashMap<UUID, Entry>()
        for (p in network) {
            if (selfId == p.server() || localUuids.contains(p.uuid())) continue
            val skin = if (p.skinValue().isNullOrEmpty()) null else p.skinValue()
            out[p.uuid()] = Entry(
                p.username(), displayName(p.prefix(), p.username(), p.onHub()),
                p.weight(), skin, if (skin == null) null else p.skinSignature(),
            )
        }
        return out
    }

    /** What to send: entries to add, entries whose text or place changed, uuids to remove. */
    @JvmRecord
    data class Diff(val add: Map<UUID, Entry>, val rename: Map<UUID, Entry>, val remove: Set<UUID>) {
        fun isEmpty(): Boolean = add.isEmpty() && rename.isEmpty() && remove.isEmpty()
    }

    /**
     * `shown` is what the players' lists hold now, `wanted` what they should. Someone shown
     * who is real here now (`localUuids`) is dropped without a remove: the same uuid is the
     * server's own entry, and a remove packet would delete that. (A player logging in is removed
     * before the server adds them, at login: `NetworkTablist`.) An entry whose skin changed is
     * removed and added again: a client keeps the profile of an entry it already holds.
     */
    @JvmStatic
    fun diff(shown: Map<UUID, Entry>, wanted: Map<UUID, Entry>, localUuids: Set<UUID>): Diff {
        val add = LinkedHashMap<UUID, Entry>()
        val rename = LinkedHashMap<UUID, Entry>()
        val remove = LinkedHashSet<UUID>()
        wanted.forEach { (id, entry) ->
            val old = shown[id]
            if (old == null) {
                add[id] = entry
            } else if (!old.sameSkin(entry)) {
                remove.add(id)
                add[id] = entry
            } else if (old != entry) {
                rename[id] = entry
            }
        }
        for (id in shown.keys) {
            if (!wanted.containsKey(id) && !localUuids.contains(id)) remove.add(id)
        }
        return Diff(add, rename, remove)
    }

    /** True once `failures` refreshes in a row failed and the fake entries should go. */
    @JvmStatic
    fun clearAfterFailures(failures: Int): Boolean = failures >= MAX_FAILURES
}
