package me.hektortm.wossystems.systems.magic.cast

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class ClickRouterTest {

    /** A listener that is [live] and answers each click with [click]. */
    private fun listener(live: Boolean = true, click: () -> Boolean) = object : ClickRouter.Listener {
        override fun live() = live
        override fun click() = click()
    }

    @Test
    fun newestFirst() {
        val router = ClickRouter()
        val id = UUID.randomUUID()
        var order = 0
        router.add(id, listener { if (order == 0) order = 1; true })
        router.add(id, listener { if (order == 0) order = 2; true })
        val taken = router.offer(id, false)
        assertThat(taken).isTrue()
        assertThat(order).isEqualTo(2)
    }

    @Test
    fun usedUpRemoved() {
        val router = ClickRouter()
        val id = UUID.randomUUID()
        var clicks = 0
        router.add(id, listener { ++clicks >= 2 })
        assertThat(router.offer(id, false)).isTrue()
        assertThat(clicks).isEqualTo(1)
        assertThat(router.offer(id, false)).isTrue()
        assertThat(clicks).isEqualTo(2)
        assertThat(router.offer(id, false)).isFalse()
    }

    @Test
    fun deadListenerSkipped() {
        val router = ClickRouter()
        val id = UUID.randomUUID()
        var secondCalled = false
        router.add(id, listener { secondCalled = true; true })
        router.add(id, listener(live = false) { true })
        assertThat(router.offer(id, false)).isTrue()
        assertThat(secondCalled).isTrue()
    }

    @Test
    fun sneakAlwaysCasts() {
        val router = ClickRouter()
        val id = UUID.randomUUID()
        var clicked = false
        router.add(id, listener { clicked = true; true })
        assertThat(router.offer(id, true)).isFalse()
        assertThat(clicked).isFalse()
    }

    @Test
    fun clearOnQuit() {
        val router = ClickRouter()
        val id = UUID.randomUUID()
        router.add(id, listener { true })
        router.clear(id)
        assertThat(router.offer(id, false)).isFalse()
    }
}
