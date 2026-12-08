package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonParser
import me.hektortm.wossystems.placeholder.Placeholders
import me.hektortm.wossystems.systems.citems.CitemValues.Cmp
import me.hektortm.wossystems.systems.citems.CitemValues.Def
import me.hektortm.wossystems.systems.citems.CitemValues.Rule
import me.hektortm.wossystems.util.Operations
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** A custom item's values: their settings, the numbers on each copy, the remove rule and the placeholders. */
class CitemValuesTest {

    private fun data(json: String) = JsonParser.parseString(json).asJsonObject

    private fun fill(text: String, lookup: (Placeholders.Token) -> String?): String? =
        Placeholders.replace(text) { lookup(it) }

    private val noOther: (Placeholders.Token) -> String? = { null }

    @Test
    fun defsReadNameStartAndMax() {
        val defs = CitemValues.defs(data("""{"values":[{"name":"classes","start":0,"max":5},{"name":"tries"}]}"""))
        assertThat(defs).containsExactly(Def("classes", 0, 5), Def("tries", 0, null))
    }

    @Test
    fun defsSkipBadNamesAndDuplicates() {
        val defs = CitemValues.defs(data(
            """{"values":[{"name":"Bad Name"},{"name":""},{"name":"classes","max":5},{"name":"classes","max":9}]}""",
        ))
        assertThat(defs).containsExactly(Def("classes", 0, 5))
    }

    @Test
    fun defsFixImpossibleBounds() {
        val defs = CitemValues.defs(data("""{"values":[{"name":"a","start":-3},{"name":"b","start":4,"max":2}]}"""))
        assertThat(defs).containsExactly(Def("a", 0, null), Def("b", 4, 4))
    }

    @Test
    fun defsAreEmptyWithoutValues() {
        assertThat(CitemValues.defs(data("""{"material":"PAPER"}"""))).isEmpty()
        assertThat(CitemValues.defs(data("""{"values":"nonsense"}"""))).isEmpty()
    }

    @Test
    fun defsRoundTripAsStoredOnTheItem() {
        val defs = listOf(Def("classes", 0, 5), Def("tries", 2, null))
        assertThat(CitemValues.readDefs(CitemValues.writeDefs(defs))).containsExactlyEntriesOf(
            linkedMapOf("classes" to defs[0], "tries" to defs[1]),
        )
        assertThat(CitemValues.readDefs(null)).isEmpty()
        assertThat(CitemValues.readDefs("garbage")).isEmpty()
    }

    @Test
    fun aCopyWithoutANumberReadsTheStart() {
        assertThat(CitemValues.current(emptyMap(), Def("c", 2, 5))).isEqualTo(2)
    }

    @Test
    fun currentClampsAStoredNumberAboveANewMax() {
        assertThat(CitemValues.current(mapOf("c" to 9L), Def("c", 0, 5))).isEqualTo(5)
    }

    @Test
    fun changeClampsEveryOperation() {
        val def = Def("c", 1, 5)
        assertThat(CitemValues.change(4, Operations.GIVE, 3, def)).isEqualTo(5)
        assertThat(CitemValues.change(2, Operations.TAKE, 9, def)).isEqualTo(0)
        assertThat(CitemValues.change(2, Operations.SET, 99, def)).isEqualTo(5)
        assertThat(CitemValues.change(2, Operations.SET, -2, def)).isEqualTo(0)
        assertThat(CitemValues.change(4, Operations.RESET, 0, def)).isEqualTo(1)
        assertThat(CitemValues.change(0, Operations.GIVE, 10, Def("c", 0, null))).isEqualTo(10)
    }

    @Test
    fun numbersWithoutADefinitionAreIgnored() {
        val lookup = CitemValues.lookup(mapOf("old" to 3L), emptyMap(), noOther)
        assertThat(fill("{citem.value:old}", lookup)).isEqualTo("{citem.value:old}")
    }

    @Test
    fun ruleParsesEveryOperator() {
        assertThat(CitemValues.parseRule("classes>=5")).isEqualTo(Rule("classes", Cmp.GE, 5))
        assertThat(CitemValues.parseRule("classes<=5")).isEqualTo(Rule("classes", Cmp.LE, 5))
        assertThat(CitemValues.parseRule("classes>5")).isEqualTo(Rule("classes", Cmp.GT, 5))
        assertThat(CitemValues.parseRule("classes<5")).isEqualTo(Rule("classes", Cmp.LT, 5))
        assertThat(CitemValues.parseRule("classes=5")).isEqualTo(Rule("classes", Cmp.EQ, 5))
    }

    @Test
    fun ruleMatchesItsOperator() {
        assertThat(Rule("c", Cmp.GE, 5).matches(5)).isTrue()
        assertThat(Rule("c", Cmp.GE, 5).matches(4)).isFalse()
        assertThat(Rule("c", Cmp.GT, 5).matches(5)).isFalse()
        assertThat(Rule("c", Cmp.LE, 5).matches(5)).isTrue()
        assertThat(Rule("c", Cmp.LT, 5).matches(5)).isFalse()
        assertThat(Rule("c", Cmp.EQ, 5).matches(5)).isTrue()
        assertThat(Rule("c", Cmp.EQ, 5).matches(6)).isFalse()
    }

    @Test
    fun parseRejectsBadRules() {
        for (text in listOf("classes", ">=5", "classes>=x", "Classes>=5", "classes=>5", "classes>=", "classes>=-1")) {
            assertThat(CitemValues.parseRule(text)).describedAs(text).isNull()
        }
    }

    @Test
    fun conditionTargetNeedsBothParts() {
        assertThat(CitemValues.conditionTarget("contract:classes")).isEqualTo("contract" to "classes")
        for (value in listOf("contract", "contract:", ":classes", null)) {
            assertThat(CitemValues.conditionTarget(value)).describedAs(value.toString()).isNull()
        }
    }

    @Test
    fun lookupAnswersValueAndMax() {
        val defs = CitemValues.readDefs(CitemValues.writeDefs(listOf(Def("classes", 0, 5), Def("tries", 0, null))))
        val lookup = CitemValues.lookup(mapOf("classes" to 3L), defs, noOther)
        assertThat(fill("{citem.value:classes}/{citem.max:classes}", lookup)).isEqualTo("3/5")
        assertThat(fill("{citem.value:tries} {citem.max:tries}", lookup)).isEqualTo("0 {citem.max:tries}")
    }

    @Test
    fun citemTokensNeverReachTheOtherLookup() {
        val saved = FrozenValues.read(null)
        val frozen = FrozenValues.lookup(saved) { "X" }
        val defs = CitemValues.readDefs(CitemValues.writeDefs(listOf(Def("classes", 0, 5))))
        val lookup = CitemValues.lookup(mapOf("classes" to 3L), defs, frozen)

        val text = fill("{citem.value:classes} {citem.value:nope} {player_name}", lookup)

        assertThat(text).isEqualTo("3 {citem.value:nope} X")
        assertThat(saved).containsOnlyKeys("player_name")
    }

    @Test
    fun numbersRoundTrip() {
        val numbers = mapOf("a" to 1L, "b" to 7L)
        assertThat(CitemValues.readNumbers(CitemValues.writeNumbers(numbers))).containsExactlyEntriesOf(numbers)
        assertThat(CitemValues.readNumbers("garbage")).isEmpty()
        assertThat(CitemValues.readNumbers(null)).isEmpty()
    }

    private val ab = CitemValues.readDefs(CitemValues.writeDefs(listOf(Def("a", 0, 5), Def("b", 2, null))))

    @Test
    fun equalNumbersAreStoredTheSameWay() {
        // Written in another order, or after a reset to the start: the same stored text, so the copies stack
        val one = CitemValues.writeNumbers(CitemValues.normalize(linkedMapOf("b" to 7L, "a" to 1L), ab))
        val two = CitemValues.writeNumbers(CitemValues.normalize(linkedMapOf("a" to 1L, "b" to 7L), ab))
        assertThat(one).isEqualTo(two)
        assertThat(CitemValues.normalize(mapOf("a" to 0L, "b" to 2L), ab)).isEmpty()
    }

    @Test
    fun normalizeDropsNamesWithoutADefinition() {
        assertThat(CitemValues.normalize(mapOf("old" to 3L, "a" to 4L), ab)).containsExactlyEntriesOf(mapOf("a" to 4L))
    }

    @Test
    fun aCopyMustMeetEveryRule() {
        val rules = listOf(CitemValues.Rule("classes", CitemValues.Cmp.GE, 5), CitemValues.Rule("exams", CitemValues.Cmp.GE, 2))
        assertThat(CitemValues.meetsAll(rules) { mapOf("classes" to 5L, "exams" to 2L)[it] }).isTrue()
        assertThat(CitemValues.meetsAll(rules) { mapOf("classes" to 5L, "exams" to 1L)[it] }).isFalse()
        // A value the copy's item doesn't have: never met
        assertThat(CitemValues.meetsAll(rules) { mapOf("classes" to 9L)[it] }).isFalse()
        assertThat(CitemValues.meetsAll(listOf()) { null }).isTrue()
    }

    @Test
    fun conditionStatusSaysWhatTheConditionSaw() {
        val target = "contract" to "a"
        assertThat(CitemValues.conditionStatus(null, ab, listOf(), false)).contains("<citem>:<value>")
        assertThat(CitemValues.conditionStatus("contract" to "nope", ab, listOf(), false))
            .isEqualTo("custom item 'contract' has no value 'nope'")
        assertThat(CitemValues.conditionStatus(target, ab, listOf(), false)).isEqualTo("carries none")
        assertThat(CitemValues.conditionStatus(target, ab, listOf(3L, 0L), false)).isEqualTo("carries 3, 0")
        assertThat(CitemValues.conditionStatus(target, ab, listOf(), true)).isEqualTo("holds none")
        assertThat(CitemValues.conditionStatus(target, ab, listOf(4L), true)).isEqualTo("holds one at 4")
    }
}
