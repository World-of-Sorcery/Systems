package me.hektortm.wossystems.systems.linking.sub

import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID
import java.util.concurrent.Executor

/** `/link website <code>`: the website is asked off the main thread, the player told on it. */
class WebsiteTest {

    private val offMain = ArrayList<Runnable>()
    private val onMain = ArrayList<Runnable>()

    private fun player(): Player {
        val p = mock(Player::class.java)
        `when`(p.uniqueId).thenReturn(UUID.randomUUID())
        `when`(p.name).thenReturn("Steve")
        return p
    }

    private fun website(answer: (String, UUID, String) -> Int): Website =
        Website(answer, Executor { offMain.add(it) }, Executor { onMain.add(it) })

    @Test
    fun theRequestRunsOffTheMainThreadAndTheAnswerOnIt() {
        var asked: String? = null
        val p = player()
        website { code, _, name -> asked = "$code $name"; 200 }.execute(p, arrayOf("abc"))

        verify(p, never()).sendMessage(anyString())
        offMain.single().run()
        verify(p, never()).sendMessage(anyString())
        org.assertj.core.api.Assertions.assertThat(asked).isEqualTo("abc Steve")
        onMain.single().run()
        verify(p).sendMessage("§aYour account has been successfully linked!")
    }

    @Test
    fun aRefusedCodeIsReported() {
        val p = player()
        website { _, _, _ -> 400 }.execute(p, arrayOf("bad"))
        offMain.single().run()
        onMain.single().run()
        verify(p).sendMessage("§cLink failed. Please check the code and try again.")
    }

    @Test
    fun anErrorIsReportedOnTheMainThread() {
        val p = player()
        website { _, _, _ -> throw java.io.IOException("refused") }.execute(p, arrayOf("abc"))
        offMain.single().run()
        verify(p, never()).sendMessage(anyString())
        onMain.single().run()
        verify(p).sendMessage("§cAn error occurred while linking: refused")
    }

    @Test
    fun withoutACodeOnlyTheUsageIsShown() {
        val p = player()
        website { _, _, _ -> 200 }.execute(p, arrayOf())
        verify(p).sendMessage("Usage: /link website <code>")
        org.assertj.core.api.Assertions.assertThat(offMain).isEmpty()
    }
}
