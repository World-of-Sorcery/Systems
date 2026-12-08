package me.hektortm.wossystems.content

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.Optional
import java.util.concurrent.atomic.AtomicInteger

class ContentStoreTest {

    /** In-memory source whose contents a test can change between loads. */
    class FakeSource : ContentStore.Source<String> {
        val data = HashMap<String, String>()

        override fun loadAll(): Map<String, String> = HashMap(data)

        override fun loadOne(id: String): Optional<String> = Optional.ofNullable(data[id])
    }

    @Test
    fun preloadReplacesTheWholeCache() {
        val src = FakeSource()
        val store = ContentStore("things", "Thing", src)
        src.data["a"] = "A"
        src.data["b"] = "B"
        store.preload()
        assertThat(store.all()).containsExactlyInAnyOrder("A", "B")

        src.data.remove("a")
        store.preload()
        assertThat(store.exists("a")).isFalse() // removed upstream → gone
        assertThat(store.get("b")).isEqualTo("B")
    }

    @Test
    fun reloadUpdatesOrEvictsOneEntity() {
        val src = FakeSource()
        val store = ContentStore("things", "Thing", src)
        src.data["a"] = "A"
        store.preload()

        src.data["a"] = "A2"
        assertThat(store.reload("a")).isEqualTo(ContentStore.Reload.UPDATED)
        assertThat(store.get("a")).isEqualTo("A2")

        src.data.remove("a")
        assertThat(store.reload("a")).isEqualTo(ContentStore.Reload.DELETED)
        assertThat(store.get("a")).isNull()
    }

    @Test
    fun reloadingAnEntityTheStoreDidNotHoldIsACreate() {
        val src = FakeSource()
        val store = ContentStore("things", "Thing", src)
        store.preload()

        src.data["new"] = "N"
        assertThat(store.reload("new")).isEqualTo(ContentStore.Reload.CREATED)
        assertThat(store.reload("new")).isEqualTo(ContentStore.Reload.UPDATED)

        // Deleted and made again under the same id: created again.
        src.data.remove("new")
        assertThat(store.reload("new")).isEqualTo(ContentStore.Reload.DELETED)
        src.data["new"] = "N2"
        assertThat(store.reload("new")).isEqualTo(ContentStore.Reload.CREATED)
    }

    @Test
    fun replaceMatchingSwapsOnlyTheMatchingKeys() {
        val store = ContentStore("conds", "Condition", FakeSource())
        store.replaceMatching({ true }, mapOf("interaction:x:1" to "old", "interaction:y:1" to "keep"))

        store.replaceMatching({ k -> k.startsWith("interaction:x:") }, mapOf("interaction:x:2" to "new"))

        assertThat(store.asMap()).containsOnlyKeys("interaction:x:2", "interaction:y:1")
    }

    @Test
    fun listenersRunAfterEveryChange() {
        val src = FakeSource()
        val calls = AtomicInteger()
        val store = ContentStore("things", "Thing", src).onChange { calls.incrementAndGet() }
        store.preload()
        store.reload("missing")
        assertThat(calls.get()).isEqualTo(2)
    }

    @Test
    fun nullIdIsNeverFound() {
        val store = ContentStore("things", "Thing", FakeSource())
        assertThat(store.get(null)).isNull()
        assertThat(store.exists(null)).isFalse()
    }
}
