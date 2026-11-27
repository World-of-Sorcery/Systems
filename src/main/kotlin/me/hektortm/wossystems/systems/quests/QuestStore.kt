package me.hektortm.wossystems.systems.quests

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.systems.quests.model.QuestDef
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger

/**
 * The published quests and sequences. The newest version of each comes from
 * `GET /v1/content/quests/published` and is reloaded by the webhook when
 * one is published; an older version a player's run is still on is fetched
 * once with `GET /v1/content/quests/{id}/versions/{n}`. Drafts never
 * reach the game.
 */
class QuestStore(s: ApiServices) {

    private val older: MutableMap<String, QuestDef> = ConcurrentHashMap()

    /** Quest id → title (a published version carries none; the drafts do). */
    private val titles: MutableMap<String, String> = ConcurrentHashMap()

    /** Where the engine saves runs and completions. */
    @get:JvmName("writer") val writer: ApiWriter = s.writer
    private val api: WosApi = s.api
    private val log: Logger = s.log
    private val latest: ContentStore<QuestDef> = s.content.register(ContentStore("quests", "Quest", Source()))

    /** The quest's title, or its id made readable while none is known. */
    fun title(id: String): String {
        val t = titles[id]
        return if (t == null || t.isBlank()) QuestRules.pretty(id) else t
    }

    fun store(): ContentStore<QuestDef> = latest

    fun latest(id: String?): QuestDef? = latest.get(id)

    fun all(): Collection<QuestDef> = latest.all()

    /** A version that is already known (the newest, or an older one fetched before). */
    fun version(id: String, version: Int): QuestDef? {
        val d = latest.get(id)
        if (d != null && d.version == version) return d
        return older["$id@$version"]
    }

    /** Fetches an older version (blocking: never on the main thread). */
    fun fetch(id: String, version: Int): QuestDef? {
        version(id, version)?.let { return it }
        return try {
            val json = api.getJson(BASE + "/" + enc(id) + "/versions/" + version)
            if (json == null || !json.isJsonObject) return null
            val d = QuestDef.parse(json.asJsonObject)
            older["$id@$version"] = d
            d
        } catch (e: ApiException) {
            log.warning("[Quests] could not load " + id + " version " + version + ": " + e.message)
            null
        }
    }

    /** The published list, and one quest's newest published version. */
    private inner class Source : ContentStore.Source<QuestDef> {
        override fun loadAll(): Map<String, QuestDef> {
            val out = LinkedHashMap<String, QuestDef>()
            val list = api.getJson(BASE)
            if (list != null && list.isJsonArray) {
                for (e in list.asJsonArray) {
                    if (e.isJsonObject) titles[Json.str(e.asJsonObject, "id", "")] = Json.str(e.asJsonObject, "title", "")
                }
            }
            val json = api.getJson("$BASE/published")
            if (json == null || !json.isJsonArray) return out
            for (e in json.asJsonArray) {
                if (!e.isJsonObject) continue
                try {
                    val d = QuestDef.parse(e.asJsonObject)
                    out[d.id] = d
                } catch (ex: RuntimeException) {
                    log.warning("[Quests] skipped a published quest — $ex")
                }
            }
            return out
        }

        override fun loadOne(id: String): Optional<QuestDef> {
            try {
                val draft = api.getJson(BASE + "/" + enc(id))
                if (draft == null || !draft.isJsonObject) return Optional.empty()
                titles[id] = Json.str(draft.asJsonObject, "title", "")
                val version = Json.integer(draft.asJsonObject, "published_version", 0)
                if (version <= 0) return Optional.empty() // never published: not in the game
                val row = api.getJson(BASE + "/" + enc(id) + "/versions/" + version)
                return if (row != null && row.isJsonObject) Optional.of(QuestDef.parse(row.asJsonObject)) else Optional.empty()
            } catch (e: ApiException) {
                if (e.isNotFound) return Optional.empty()
                throw e
            }
        }
    }

    private companion object {
        const val BASE = "/v1/content/quests"

        fun enc(id: String): String = URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20")
    }
}
