package me.hektortm.wossystems.content

import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Optional
import java.util.function.Function
import java.util.logging.Logger

/**
 * [ContentStore.Source] backed by a wos-api content resource.
 *
 * - [flat]: the collection endpoint returns complete entities
 *   (`GET /v1/content/constants` → every constant).
 * - [tree]: the collection lists ids only and each entity is
 *   assembled by `GET /v1/content/<key>/<id>` (guis, dialogs, interactions, loottables).
 *
 * The mapper turns one JSON object into the domain model; an entity whose
 * mapping throws is skipped and logged, so one bad row never blocks the rest.
 */
class ApiSource<T : Any> private constructor(
    private val api: WosApi,
    private val collection: String,
    private val idField: String,
    private val tree: Boolean,
    private val mapper: Mapper<T>,
    private val log: Logger,
) : ContentStore.Source<T> {

    /** Maps a JSON entity to the model. May throw on malformed data. */
    fun interface Mapper<T> {
        @Throws(Exception::class)
        fun map(json: JsonObject): T
    }

    @Throws(ApiException::class)
    override fun loadAll(): Map<String, T> {
        val rows = api.getJson(collection).asJsonArray
        val out = LinkedHashMap<String, T>()
        for (el in rows) {
            val row = el.asJsonObject
            val id = row.get(idField).asString
            if (tree) {
                loadOne(id).ifPresent { out[id] = it }
            } else {
                val mapped = mapSafely(id, row)
                if (mapped != null) out[id] = mapped
            }
        }
        return out
    }

    @Throws(ApiException::class)
    override fun loadOne(id: String): Optional<T> {
        val path = collection + "/" + encode(id)
        try {
            val json = api.getJson(path)
            if (json == null || !json.isJsonObject) return Optional.empty()
            return Optional.ofNullable(mapSafely(id, json.asJsonObject))
        } catch (e: ApiException) {
            if (e.isNotFound) return Optional.empty()
            throw e
        }
    }

    private fun mapSafely(id: String, json: JsonObject): T? =
        try {
            mapper.map(json)
        } catch (e: Exception) {
            log.warning("[Content] $collection: skipped '$id' — $e")
            null
        }

    companion object {
        /** Entities come complete from the collection endpoint. */
        @JvmStatic
        fun <T : Any> flat(api: WosApi, collection: String, idField: String, mapper: Mapper<T>, log: Logger): ApiSource<T> =
            ApiSource(api, collection, idField, false, mapper, log)

        /** The collection lists ids; each entity is fetched as a tree. */
        @JvmStatic
        fun <T : Any> tree(api: WosApi, collection: String, mapper: Mapper<T>, log: Logger): ApiSource<T> =
            ApiSource(api, collection, "id", true, mapper, log)

        private fun encode(id: String): String = URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20")

        /** Convenience: map a JSON object into a record/class via Gson (snake_case). */
        @JvmStatic
        fun <R> gson(type: Class<R>): Function<JsonObject, R> = Function { json -> WosApi.GSON.fromJson(json, type) }
    }
}
