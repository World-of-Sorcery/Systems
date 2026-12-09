package me.hektortm.wossystems.systems.interactions.npclook

import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.WoSSystems
import org.bukkit.Bukkit
import java.util.concurrent.ConcurrentHashMap

/** A signed skin texture; [key] tells skins apart in a look's fingerprint (library sha1 or `player:<name>`). */
data class SignedSkin(val value: String, val signature: String, val key: String)

/**
 * The skins looks use, fetched off the main thread and kept: library skins until the API says
 * a new picture was signed ([forgetLibrary]), player names for an hour, misses for five minutes.
 * [get] never waits: it answers what is known (null at first) and starts one fetch per skin;
 * [onReady] is called after a fetch found one, so the looks are drawn again with it.
 */
class NpcSkins(
    private val library: (Long) -> SignedSkin?,
    private val byName: (String) -> SignedSkin?,
    private val async: (Runnable) -> Unit,
    private val clock: () -> Long,
    private val onReady: () -> Unit,
) {
    private class Entry(val skin: SignedSkin?, val until: Long)

    private val cache = ConcurrentHashMap<String, Entry>()
    private val pending = ConcurrentHashMap.newKeySet<String>()

    fun get(ref: SkinRef): SignedSkin? {
        val key = keyOf(ref)
        val known = cache[key]
        if (known != null && clock() < known.until) return known.skin
        if (pending.add(key)) async { fetch(ref, key) }
        // An expired name or a re-signed library skin keeps its old picture until the new one is here.
        return known?.skin
    }

    /** A library skin got a new signed picture: the next [get] fetches it again. */
    fun forgetLibrary(id: Long) {
        cache.computeIfPresent(keyOf(SkinRef.Library(id))) { _, e -> Entry(e.skin, 0) }
    }

    private fun fetch(ref: SkinRef, key: String) {
        val skin = try {
            when (ref) {
                is SkinRef.Library -> library(ref.id)
                is SkinRef.PlayerName -> byName(ref.name)
            }
        } catch (e: Exception) { // ApiException is a checked exception
            null
        }
        val now = clock()
        val until = when {
            skin == null -> now + MISS_MS
            ref is SkinRef.PlayerName -> now + NAME_MS
            else -> Long.MAX_VALUE
        }
        cache[key] = Entry(skin, until)
        pending.remove(key)
        if (skin != null) onReady()
    }

    private fun keyOf(ref: SkinRef): String = when (ref) {
        is SkinRef.Library -> "library:${ref.id}"
        is SkinRef.PlayerName -> "player:${ref.name.lowercase()}"
    }

    companion object {
        const val MISS_MS = 5 * 60_000L
        const val NAME_MS = 60 * 60_000L

        /**
         * The server's cache: library skins from the API (signed there; not signed yet or gone
         * = none), player names from Mojang through Paper's profile lookup.
         */
        fun live(api: WosApi, plugin: WoSSystems): NpcSkins = NpcSkins(
            library = { id -> librarySkin(api, id) },
            byName = { name -> mojangSkin(name) },
            async = { Bukkit.getScheduler().runTaskAsynchronously(plugin, it) },
            clock = System::currentTimeMillis,
            onReady = { Bukkit.getScheduler().runTask(plugin, Runnable { plugin.interactionManager.npcLooks.skinReady() }) },
        )

        private fun librarySkin(api: WosApi, id: Long): SignedSkin? {
            val o = try {
                api.getJsonOnce("/v1/server/skins/$id/signed") as? JsonObject ?: return null
            } catch (e: ApiException) {
                if (e.status() == 404 || e.status() == 409) return null
                throw e
            }
            val value = o.get("value")?.asString ?: return null
            val signature = o.get("signature")?.asString ?: return null
            return SignedSkin(value, signature, "library:" + (o.get("sha1")?.asString ?: id))
        }

        private fun mojangSkin(name: String): SignedSkin? {
            val profile = Bukkit.createProfile(name)
            if (!profile.complete(true)) return null
            val textures = profile.properties.firstOrNull { it.name == "textures" } ?: return null
            val signature = textures.signature ?: return null
            return SignedSkin(textures.value, signature, "player:" + name.lowercase())
        }
    }
}
