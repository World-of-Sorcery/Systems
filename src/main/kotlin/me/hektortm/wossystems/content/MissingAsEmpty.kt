package me.hektortm.wossystems.content

import me.hektortm.wosCore.api.ApiException
import java.util.Optional
import java.util.logging.Logger

/**
 * Wraps a [ContentStore.Source] whose collection may not exist on an older wos-api: a 404
 * on [loadAll] gives no entities (and one warning until the collection appears) instead
 * of failing the preload, so an API without that feature does not stop players from joining.
 * Every other error is thrown as before.
 */
class MissingAsEmpty<T : Any> private constructor(
    private val inner: ContentStore.Source<T>,
    private val label: String,
    private val log: Logger,
) : ContentStore.Source<T> {

    @Volatile
    private var warned = false

    @Throws(ApiException::class)
    override fun loadAll(): Map<String, T> {
        try {
            val all = inner.loadAll()
            warned = false
            return all
        } catch (e: ApiException) {
            if (!e.isNotFound) throw e
            if (!warned) {
                warned = true
                log.warning("[Content] $label: the API does not serve this yet (404); loading none.")
            }
            return mapOf()
        }
    }

    @Throws(ApiException::class)
    override fun loadOne(id: String): Optional<T> = inner.loadOne(id)

    companion object {
        @JvmStatic
        fun <T : Any> of(inner: ContentStore.Source<T>, label: String, log: Logger): ContentStore.Source<T> =
            MissingAsEmpty(inner, label, log)
    }
}
