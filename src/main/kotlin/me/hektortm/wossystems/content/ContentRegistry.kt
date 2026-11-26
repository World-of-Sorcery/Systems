package me.hektortm.wossystems.content

import me.hektortm.wosCore.api.ApiException
import org.bukkit.Bukkit
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.logging.Logger

/**
 * Every [ContentStore], keyed by the content type the portal uses.
 *
 * Owns startup loading ([preloadAll], in registration order — register
 * stores that others depend on first) and the portal's cache-invalidation webhook
 * ([reload]): any registered type reloads, so there is no per-type switch
 * to keep in sync.
 */
class ContentRegistry(private val plugin: Plugin) {
    private val log: Logger = plugin.logger
    private val stores = LinkedHashMap<String, ContentStore<*>>()

    @Volatile
    private var ready = false

    /** Registers a store under its key and returns it (for field initialisation). */
    fun <T : Any> register(store: ContentStore<T>): ContentStore<T> {
        check(stores.putIfAbsent(store.key(), store) == null) { "content type registered twice: " + store.key() }
        return store
    }

    /**
     * Loads every store. Blocking — call off the main thread. Retries with
     * backoff while the API is unavailable; returns whether everything loaded.
     * Players are refused until content is ready (see [isReady]).
     */
    fun preloadAll(): Boolean {
        for (attempt in 1..PRELOAD_ATTEMPTS) {
            try {
                for (s in stores.values) {
                    s.preload()
                    log.info("[Content] " + s.key() + ": " + s.size() + " loaded")
                }
                ready = true
                return true
            } catch (e: ApiException) {
                log.severe("[Content] preload attempt $attempt/$PRELOAD_ATTEMPTS failed: " + e.message)
                try {
                    Thread.sleep(2000L * attempt)
                } catch (ie: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
        }
        return false
    }

    /** True once every store has loaded at least once. */
    fun isReady(): Boolean = ready

    /**
     * Handles the portal's invalidation webhook: reloads one entity and shows the
     * editor (if online) the result, as the legacy DAOs did. Blocking.
     */
    fun reload(type: String, id: String, editor: UUID?) {
        val store = stores[type]
        if (store == null) {
            log.warning("[Content] webhook for unknown type '$type' (id $id)")
            return
        }
        var title: String
        if (RELOAD_ALL == id) {
            // Many entities changed at once (a big glyph sheet): the whole store again.
            try {
                store.preload()
                title = "§aReloaded " + store.size() + " " + store.label() + "s"
                log.info("[Content] " + type + ": all reloaded (" + store.size() + ")")
            } catch (e: ApiException) {
                log.warning("[Content] reload of all " + type + " failed: " + e.message)
                title = "§cReload failed: " + store.label()
            }
            notify(editor, title, type)
            return
        }
        try {
            val r = store.reload(id)
            title = when (r) {
                ContentStore.Reload.CREATED -> "§aCreated " + store.label()
                ContentStore.Reload.UPDATED -> "§aUpdated " + store.label()
                ContentStore.Reload.DELETED -> "§cDeleted " + store.label()
            }
            log.info("[Content] " + type + ":" + id + " " + r.name.lowercase())
        } catch (e: ApiException) {
            log.warning("[Content] reload " + type + ":" + id + " failed: " + e.message)
            title = "§cReload failed: " + store.label()
        }
        notify(editor, title, id)
    }

    private fun notify(editor: UUID?, title: String, id: String) {
        if (editor == null) return
        Bukkit.getScheduler().runTask(plugin, Runnable {
            @Suppress("DEPRECATION") // sendTitle with legacy texts, as before
            Bukkit.getPlayer(editor)?.sendTitle(title, "§e$id", 10, 40, 10)
        })
    }

    fun store(type: String): ContentStore<*>? = stores[type]

    companion object {
        private const val PRELOAD_ATTEMPTS = 5

        /** The webhook id that means "every entity of this type changed": the store loads again. */
        const val RELOAD_ALL = "*"
    }
}
