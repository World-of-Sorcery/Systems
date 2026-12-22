package me.hektortm.wossystems.systems.moderation.filter

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.time.Duration

/** The examples are shared with the Pensieve's test box, which must find the same (`chat-filter-cases.json`). */
class WordFilterTest {

    private fun examples(): List<JsonObject> =
        javaClass.getResourceAsStream("/chat-filter-cases.json")!!.reader().use { JsonParser.parseReader(it).asJsonArray.map { e -> e.asJsonObject } }

    @TestFactory
    fun everySharedExample(): List<DynamicTest> = examples().map { e ->
        DynamicTest.dynamicTest(e["name"].asString) {
            val text = e["text"].asString
            val hits = WordFilter(e["words"].asJsonArray.map { FilterWord.fromJson(it.asJsonObject) }).hits(text)
            assertThat(hits.map { listOf(it.start, it.end) }).isEqualTo(e["hits"].asJsonArray.map { h -> h.asJsonArray.map { it.asInt } })
            assertThat(censored(text, hits)).isEqualTo(e["shown"].asString)
        }
    }

    @Test
    fun anEmptyListFindsNothing() {
        assertThat(WordFilter(listOf()).hits("shit")).isEmpty()
    }

    @Test
    fun aWordWithoutLettersIsLeftOut() {
        assertThat(WordFilter(listOf(FilterWord("*", anywhere = true, censor = true, phrases = listOf()))).hits("a * b")).isEmpty()
    }

    @Test
    fun aHitNamesTheWordOfTheList() {
        assertThat(WordFilter(listOf(FilterWord("Shit", anywhere = false, censor = true, phrases = listOf()))).hits("sh1t").single().word).isEqualTo("Shit")
    }

    @Test
    fun aLongMessageIsFast() {
        val filter = WordFilter(List(500) { FilterWord("ss" + ('a' + it % 26) + ('a' + it / 26), anywhere = it % 2 == 0, censor = true, phrases = listOf()) })
        filter.hits("warm up")
        val start = System.nanoTime()
        filter.hits("s".repeat(256))
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(200))
    }
}
