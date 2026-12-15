package me.hektortm.wossystems.systems.dialogs

import com.google.gson.JsonParser
import me.hektortm.wossystems.condition.Condition
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Unit tests for [DialogResolver]: what one player sees, conditions checked once at open. */
class DialogResolverTest {

    private fun model(json: String) = DialogModels.parse(JsonParser.parseString(json).asJsonObject)

    /** Every condition passes when its key is one of `allowed`. */
    private fun passes(vararg allowed: String): (List<Condition>) -> Boolean =
        { conds -> conds.all { it.name in allowed } }

    private fun cond(key: String) = """{"condition_key":"$key","value":"x"}"""

    private val twoPages = """{"id":"p2"},{"id":"p3"}"""

    @Test
    fun hiddenAnswersAndLinesAreLeftOut() {
        val m = model(
            """{"id":"d","pages":[{"id":"p1",
               "line_items":[{"id":"1","text":"Hi","conditions":[]},{"id":"2","text":"VIP only","conditions":[${cond("vip")}]}],
               "answers":[{"id":"1","answer_text":"Open","conditions":[]},{"id":"2","answer_text":"Secret","conditions":[${cond("vip")}]}]}]}""",
        )
        val guest = DialogResolver.resolve(m, passes()).pages[0]
        assertThat(guest.lines).containsExactly("Hi")
        assertThat(guest.answers.map { it.source.text }).containsExactly("Open")
        val vip = DialogResolver.resolve(m, passes("vip")).pages[0]
        assertThat(vip.lines).containsExactly("Hi", "VIP only")
        assertThat(vip.answers.map { it.source.text }).containsExactly("Open", "Secret")
    }

    @Test
    fun firstPassingBranchWins() {
        val m = model(
            """{"id":"d","pages":[{"id":"p1","go_to":"p2",
               "branches":[{"id":"1","target":"p2","conditions":[${cond("a")}]},{"id":"2","target":"p3","conditions":[${cond("b")}]}],
               "answers":[{"id":"1","answer_text":"x","go_to":"p3",
                 "branches":[{"id":"3","target":"p2","conditions":[${cond("b")}]}]}]},
               $twoPages]}""",
        )
        val withB = DialogResolver.resolve(m, passes("b"))
        assertThat(withB.pages[0].answers[0].goTo).isEqualTo("p2")
        val withNone = DialogResolver.resolve(m, passes())
        assertThat(withNone.pages[0].answers[0].goTo).isEqualTo("p3")

        val pageOnly = model(
            """{"id":"d","pages":[{"id":"p1","go_to":"p2",
               "branches":[{"id":"1","target":"p2","conditions":[${cond("a")}]},{"id":"2","target":"p3","conditions":[${cond("b")}]}]},
               $twoPages]}""",
        )
        assertThat(DialogResolver.resolve(pageOnly, passes("b")).pages[0].goTo).isEqualTo("p3")
        assertThat(DialogResolver.resolve(pageOnly, passes("a", "b")).pages[0].goTo).isEqualTo("p2")
        assertThat(DialogResolver.resolve(pageOnly, passes()).pages[0].goTo).isEqualTo("p2")
    }

    @Test
    fun missingTargetsAreSkipped() {
        val m = model(
            """{"id":"d","start_branches":[{"id":"1","target":"gone","conditions":[]}],
               "pages":[{"id":"p1","go_to":"gone",
                 "branches":[{"id":"2","target":"gone","conditions":[]},{"id":"3","target":"p3","conditions":[]}],
                 "answers":[{"id":"1","answer_text":"x","go_to":"gone"}]},$twoPages]}""",
        )
        val r = DialogResolver.resolve(m, passes())
        assertThat(r.startPage).isEqualTo("p1")
        assertThat(r.pages[0].answers[0].goTo).isNull()

        val noAnswers = model(
            """{"id":"d","pages":[{"id":"p1","go_to":"gone","branches":[{"id":"2","target":"gone","conditions":[]}]},$twoPages]}""",
        )
        assertThat(DialogResolver.resolve(noAnswers, passes()).pages[0].goTo).isNull()
    }

    @Test
    fun startBranchesPickTheStartPage() {
        val m = model(
            """{"id":"d","start_branches":[{"id":"1","target":"p3","conditions":[${cond("back")}]}],"pages":[{"id":"p1"},$twoPages]}""",
        )
        assertThat(DialogResolver.resolve(m, passes("back")).startPage).isEqualTo("p3")
        assertThat(DialogResolver.resolve(m, passes()).startPage).isEqualTo("p1")
    }

    @Test
    fun allAnswersHiddenFallsBackToThePageGoTo() {
        val m = model(
            """{"id":"d","pages":[{"id":"p1","go_to":"p2",
               "answers":[{"id":"1","answer_text":"x","conditions":[${cond("vip")}]}]},$twoPages]}""",
        )
        assertThat(DialogResolver.resolve(m, passes()).pages[0].answers).isEmpty()
        assertThat(DialogResolver.resolve(m, passes()).pages[0].goTo).isEqualTo("p2")
        // LuxDialogues turns answers off on a page with a go-to: no go-to while one shows.
        assertThat(DialogResolver.resolve(m, passes("vip")).pages[0].goTo).isNull()
    }

    @Test
    fun allLinesHiddenLeavesOneEmptyLine() {
        val m = model(
            """{"id":"d","pages":[{"id":"p1","line_items":[{"id":"1","text":"VIP","conditions":[${cond("vip")}]}]},{"id":"p2"}]}""",
        )
        val r = DialogResolver.resolve(m, passes())
        assertThat(r.pages[0].lines).containsExactly("")
        assertThat(r.pages[1].lines).containsExactly("") // a page saved without lines
    }

    @Test
    fun noPagesMeansNoStartPage() {
        val r = DialogResolver.resolve(model("""{"id":"d","pages":[]}"""), passes())
        assertThat(r.startPage).isNull()
        assertThat(r.pages).isEmpty()
    }
}
