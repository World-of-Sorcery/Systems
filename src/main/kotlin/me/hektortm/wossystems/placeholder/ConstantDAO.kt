package me.hektortm.wossystems.placeholder

import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import java.util.logging.Logger

/** Server-wide key/value [Constant]s, served from wos-api (`/v1/content/constants`). */
class ConstantDAO(registry: ContentRegistry, api: WosApi, log: Logger) {
    private val store: ContentStore<Constant> = registry.register(
        ContentStore(
            "constants", "Constant",
            ApiSource.flat(api, "/v1/content/constants", "id", { j -> Constant(Json.str(j, "id"), Json.str(j, "value")) }, log),
        ),
    )

    /** The constant, or `null` if no such constant exists. */
    fun getConstant(id: String?): Constant? = store.get(id)
}
