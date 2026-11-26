package me.hektortm.wossystems.content

import com.google.gson.JsonObject
import com.sun.net.httpserver.HttpServer
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger

/**
 * Exercises ApiSource + the real WosApi client against an in-process HTTP server
 * that answers like wos-api (JSON bodies, error envelope, bearer token).
 */
class ApiSourceTest {

    private lateinit var server: HttpServer
    private val routes = ConcurrentHashMap<String, String>()

    @Volatile
    private var lastAuth: String? = null
    private lateinit var api: WosApi

    @BeforeEach
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            lastAuth = ex.requestHeaders.getFirst("Authorization")
            var body = routes[ex.requestURI.rawPath]
            var status = 200
            if (body == null) {
                status = 404
                body = "{\"error\":{\"code\":\"not_found\",\"message\":\"no such thing\"}}"
            } else if (body.startsWith("!")) {
                status = Integer.parseInt(body.substring(1, 4))
                body = "{\"error\":{\"code\":\"boom\",\"message\":\"server error\"}}"
            }
            val bytes = body.toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        api = WosApi("http://127.0.0.1:" + server.address.port, "plugin-token", Duration.ofSeconds(2), LOG)
    }

    @AfterEach
    fun stop() {
        server.stop(0)
    }

    @Test
    fun flatSourceMapsEveryRowAndSendsTheToken() {
        routes["/v1/content/constants"] = "[{\"id\":\"a\",\"value\":\"1\"},{\"id\":\"b\",\"value\":\"2\"}]"
        val src = ApiSource.flat(api, "/v1/content/constants", "id", { j -> Json.str(j, "value")!! }, LOG)

        assertThat(src.loadAll()).containsEntry("a", "1").containsEntry("b", "2")
        assertThat(lastAuth).isEqualTo("Bearer plugin-token")
    }

    @Test
    fun aRowThatFailsToMapIsSkippedNotFatal() {
        routes["/v1/content/things"] = "[{\"id\":\"good\",\"n\":1},{\"id\":\"bad\",\"n\":\"x\"}]"
        val src = ApiSource.flat(api, "/v1/content/things", "id", { j -> j.get("n").asInt }, LOG)

        assertThat(src.loadAll()).containsOnlyKeys("good")
    }

    @Test
    fun treeSourceFetchesEachEntity() {
        routes["/v1/content/guis"] = "[{\"id\":\"menu\"},{\"id\":\"shop\"}]"
        routes["/v1/content/guis/menu"] = "{\"gui\":{\"id\":\"menu\",\"title\":\"Menu\"}}"
        routes["/v1/content/guis/shop"] = "{\"gui\":{\"id\":\"shop\",\"title\":\"Shop\"}}"
        val src = ApiSource.tree(api, "/v1/content/guis", { j -> Json.str(Json.`object`(j, "gui"), "title")!! }, LOG)

        assertThat(src.loadAll()).containsEntry("menu", "Menu").containsEntry("shop", "Shop")
    }

    @Test
    fun loadOneOfADeletedEntityIsEmpty() {
        val src = ApiSource.flat<JsonObject>(api, "/v1/content/citems", "id", { j -> j }, LOG)
        assertThat(src.loadOne("gone")).isEmpty()
    }

    @Test
    fun idsAreUrlEncoded() {
        routes["/v1/content/channels/team%20chat"] = "{\"name\":\"team chat\"}"
        val src = ApiSource.flat(api, "/v1/content/channels", "name", { j -> Json.str(j, "name")!! }, LOG)
        assertThat(src.loadOne("team chat")).contains("team chat")
    }

    @Test
    fun serverErrorsSurfaceAsUnavailable() {
        routes["/v1/content/constants"] = "!503"
        val src = ApiSource.flat(api, "/v1/content/constants", "id", { "" }, LOG)

        assertThatThrownBy { src.loadAll() }
            .isInstanceOfSatisfying(ApiException::class.java) { assertThat(it.isUnavailable).isTrue() }
    }

    @Test
    fun missingAsEmptyTurnsA404CollectionIntoNoEntitiesWithOneWarning() {
        val warnings = ArrayList<String>()
        val log = Logger.getLogger("test.missing")
        log.useParentHandlers = false
        log.addHandler(
            object : Handler() {
                override fun publish(r: LogRecord) {
                    if (r.level == Level.WARNING) warnings.add(r.message)
                }

                override fun flush() {}

                override fun close() {}
            },
        )
        val src = MissingAsEmpty.of(ApiSource.flat(api, "/v1/content/rpglyphs/published", "id", { j -> Json.str(j, "id")!! }, LOG), "rpglyphs", log)

        assertThat(src.loadAll()).isEmpty()
        assertThat(src.loadAll()).isEmpty()
        assertThat(warnings).hasSize(1)

        routes["/v1/content/rpglyphs/published"] = "[{\"id\":\"coin\"}]"
        assertThat(src.loadAll()).containsOnlyKeys("coin")
    }

    @Test
    fun missingAsEmptyStillThrowsOtherErrors() {
        routes["/v1/content/rpglyphs/published"] = "!503"
        val src = MissingAsEmpty.of(ApiSource.flat(api, "/v1/content/rpglyphs/published", "id", { "" }, LOG), "rpglyphs", LOG)

        assertThatThrownBy { src.loadAll() }
            .isInstanceOfSatisfying(ApiException::class.java) { assertThat(it.isUnavailable).isTrue() }
    }

    @Test
    fun unreachableApiIsUnavailable() {
        val dead = WosApi("http://127.0.0.1:1", "t", Duration.ofMillis(300), LOG)
        val src = ApiSource.flat(dead, "/v1/content/constants", "id", { "" }, LOG)

        assertThatThrownBy { src.loadAll() }
            .isInstanceOfSatisfying(ApiException::class.java) { assertThat(it.status()).isZero() }
    }

    private companion object {
        val LOG: Logger = Logger.getLogger("test")
    }
}
