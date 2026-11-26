package me.hektortm.wossystems.systems.crecipes

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** [CrecipeRules.bookUpdate]: which recipe book entries a player gains and loses. */
class BookUpdateTest {

    @Test
    fun onlyWhatChangedIsTouched() {
        val wanted = setOf("a", "b")
        val discovered = setOf("b", "c")
        val update = CrecipeRules.bookUpdate(listOf("a", "b", "c", "d"), { it in wanted }, { it in discovered })
        assertThat(update.discover).containsExactly("a")
        assertThat(update.undiscover).containsExactly("c")
        assertThat(update.isEmpty).isFalse()
    }

    @Test
    fun aBookThatMatchesNeedsNothing() {
        val update = CrecipeRules.bookUpdate(listOf("a", "b"), { it == "a" }, { it == "a" })
        assertThat(update.isEmpty).isTrue()
        assertThat(update.discover).isEmpty()
        assertThat(update.undiscover).isEmpty()
    }

    @Test
    fun nothingToCheckAsksNothing() {
        val update = CrecipeRules.bookUpdate(listOf<String>(), { error("no conditions to check") }, { error("no book to read") })
        assertThat(update.isEmpty).isTrue()
    }
}
