package me.hektortm.wossystems.content

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.Optional
import java.util.logging.Logger

class ContentRegistryTest {

    /** A source whose content the test changes; counts what was asked of it. */
    private class FakeSource : ContentStore.Source<String> {
        val data = HashMap<String, String>()
        var loadAll = 0
        var loadOne = 0

        override fun loadAll(): Map<String, String> {
            loadAll++
            return HashMap(data)
        }

        override fun loadOne(id: String): Optional<String> {
            loadOne++
            return Optional.ofNullable(data[id])
        }
    }

    @Test
    fun starReloadsTheWholeStore() {
        val plugin = mock(Plugin::class.java)
        `when`(plugin.logger).thenReturn(Logger.getLogger("test"))
        val registry = ContentRegistry(plugin)
        val source = FakeSource()
        source.data["a"] = "A"
        val store = registry.register(ContentStore("rpglyphs", "Glyph", source))
        store.preload()

        // A big glyph sheet was made: thousands of new glyphs, one "*" signal.
        for (i in 0 until 3000) source.data["cell_$i"] = "x"
        source.data.remove("a")
        registry.reload("rpglyphs", ContentRegistry.RELOAD_ALL, null)

        assertThat(store.size()).isEqualTo(3000)
        assertThat(store.exists("a")).isFalse()
        assertThat(source.loadAll).isEqualTo(2)
        assertThat(source.loadOne).isZero()
    }
}
