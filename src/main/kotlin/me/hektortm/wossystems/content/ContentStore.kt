package me.hektortm.wossystems.content

import me.hektortm.wosCore.api.ApiException
import java.util.Collections
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer
import java.util.function.Predicate

/**
 * In-memory cache of ONE kind of content definition (citems, guis, …), loaded
 * from wos-api. Reads are zero-latency map lookups; the cache is filled once at
 * startup ([preload]) and refreshed per entity when the portal signals
 * an edit ([reload] via [ContentRegistry]).
 *
 * Every content DAO is a thin wrapper around one (or more) stores, so the
 * load / reload / cache logic lives here exactly once.
 *
 * @param T the domain model the store holds (already built — e.g. an ItemStack)
 * @param key    the content type key the portal's webhook uses ("citems", "guis", …)
 * @param label  human name shown in reload titles ("Citem", "GUI", …)
 * @param source where entities are loaded from
 */
class ContentStore<T : Any>(private val key: String, private val label: String, private val source: Source<T>) {

    /** Where a store's entities come from (usually [ApiSource]). */
    interface Source<T : Any> {
        /** Every entity, keyed by id. Entities that fail to map are skipped (and logged) by the source. */
        @Throws(ApiException::class)
        fun loadAll(): Map<String, T>

        /** One entity; empty when it no longer exists. */
        @Throws(ApiException::class)
        fun loadOne(id: String): Optional<T>
    }

    /** Outcome of a single-entity reload: new to the cache, replaced in it, or gone from it. */
    enum class Reload { CREATED, UPDATED, DELETED }

    private val cache: MutableMap<String, T> = ConcurrentHashMap()
    private val listeners = ArrayList<Consumer<ContentStore<T>>>()

    fun key(): String = key

    fun label(): String = label

    /** Replaces the whole cache with a fresh load. */
    @Throws(ApiException::class)
    fun preload() {
        val all = source.loadAll()
        cache.keys.retainAll(all.keys)
        cache.putAll(all)
        changed()
    }

    /** Refreshes one entity (one the cache did not hold yet counts as created); evicts it if it was deleted. */
    @Throws(ApiException::class)
    fun reload(id: String): Reload {
        val fresh = source.loadOne(id)
        val result = if (fresh.isPresent) {
            if (cache.put(id, fresh.get()) == null) Reload.CREATED else Reload.UPDATED
        } else {
            cache.remove(id)
            Reload.DELETED
        }
        changed()
        return result
    }

    /**
     * Replaces every cached entry whose key matches `keys` with `fresh`
     * — for stores fed by another store's tree (e.g. the conditions embedded in an
     * interaction tree replace that interaction's conditions here).
     */
    fun replaceMatching(keys: Predicate<String>, fresh: Map<String, T>) {
        cache.keys.removeIf(keys)
        cache.putAll(fresh)
        changed()
    }

    /**
     * Local write, for the few stores whose entries the plugin itself creates
     * (world state such as placed items); the caller persists the change.
     */
    fun put(id: String, value: T) {
        cache[id] = value
        changed()
    }

    /** Local removal counterpart of [put]. */
    fun remove(id: String) {
        if (cache.remove(id) != null) changed()
    }

    /** The entity, or `null` if unknown. */
    fun get(id: String?): T? = if (id == null) null else cache[id]

    fun find(id: String?): Optional<T> = Optional.ofNullable(get(id))

    fun exists(id: String?): Boolean = id != null && cache.containsKey(id)

    /** Snapshot of every cached entity. */
    fun all(): Collection<T> = Collections.unmodifiableCollection(ArrayList(cache.values))

    /** Live read-only view keyed by id. */
    fun asMap(): Map<String, T> = Collections.unmodifiableMap(cache)

    fun size(): Int = cache.size

    /**
     * Runs `listener` after every preload/reload — for DAOs that keep a
     * derived index (e.g. fishing items grouped by rarity).
     */
    fun onChange(listener: Consumer<ContentStore<T>>): ContentStore<T> {
        listeners.add(listener)
        return this
    }

    private fun changed() {
        for (l in listeners) l.accept(this)
    }
}
