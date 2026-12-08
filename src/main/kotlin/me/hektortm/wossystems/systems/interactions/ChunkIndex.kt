package me.hektortm.wossystems.systems.interactions

/**
 * Things in the world (here: the bindings the interaction pass draws) by the chunk they stand
 * in, so a pass only looks at what is near each player instead of at every binding for every
 * player. An id stands in one place: putting it again moves it.
 */
class ChunkIndex<T> {

    private class Entry<T>(val chunk: String, val value: T)

    private val byChunk = HashMap<String, MutableMap<Any, T>>()
    private val byId = HashMap<Any, Entry<T>>()

    /** Puts `value` (known as `id`) at x / z in `world`; one already put under `id` moves here. */
    fun put(id: Any, world: String, x: Double, z: Double, value: T) {
        remove(id)
        val chunk = key(world, chunkOf(x), chunkOf(z))
        byChunk.getOrPut(chunk) { LinkedHashMap() }[id] = value
        byId[id] = Entry(chunk, value)
    }

    fun remove(id: Any) {
        val old = byId.remove(id) ?: return
        val inChunk = byChunk[old.chunk] ?: return
        inChunk.remove(id)
        if (inChunk.isEmpty()) byChunk.remove(old.chunk)
    }

    /** Everything in the chunks that reach within `range` blocks of x / z (by x and z); may include a little more. */
    fun near(world: String, x: Double, z: Double, range: Double): List<T> {
        val out = ArrayList<T>()
        for (cx in chunkOf(x - range)..chunkOf(x + range)) {
            for (cz in chunkOf(z - range)..chunkOf(z + range)) {
                byChunk[key(world, cx, cz)]?.values?.let { out.addAll(it) }
            }
        }
        return out
    }

    val size: Int
        get() = byId.size

    private companion object {
        fun chunkOf(coordinate: Double): Int = Math.floorDiv(Math.floor(coordinate).toInt(), 16)

        fun key(world: String, cx: Int, cz: Int): String = "$world:$cx:$cz"
    }
}
