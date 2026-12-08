package me.hektortm.wossystems.systems.citems.cmd

import me.hektortm.wossystems.systems.citems.CitemValues.Cmp
import me.hektortm.wossystems.systems.citems.CitemValues.Rule
import me.hektortm.wossystems.systems.citems.cmd.sub.CitemArgs
import me.hektortm.wossystems.systems.citems.cmd.sub.CitemArgs.RemoveArgs
import me.hektortm.wossystems.systems.citems.cmd.sub.CitemArgs.ValueArgs
import me.hektortm.wossystems.util.Operations
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The arguments of `/citem value` and of `/citem remove` with a value rule. */
class CitemArgsTest {

    private fun args(vararg words: String) = arrayOf(*words)

    @Test
    fun valueReadsEveryOperation() {
        assertThat(CitemArgs.value(args("add", "Paul", "contract", "classes", "1")))
            .isEqualTo(ValueArgs(Operations.GIVE, "Paul", "contract", "classes", 1))
        assertThat(CitemArgs.value(args("TAKE", "Paul", "contract", "classes", "2")))
            .isEqualTo(ValueArgs(Operations.TAKE, "Paul", "contract", "classes", 2))
        assertThat(CitemArgs.value(args("set", "Paul", "contract", "classes", "5")))
            .isEqualTo(ValueArgs(Operations.SET, "Paul", "contract", "classes", 5))
        assertThat(CitemArgs.value(args("reset", "Paul", "contract", "classes")))
            .isEqualTo(ValueArgs(Operations.RESET, "Paul", "contract", "classes", 0))
    }

    @Test
    fun valueRejectsBadShapes() {
        assertThat(CitemArgs.value(args("add", "Paul", "contract", "classes"))).isNull()
        assertThat(CitemArgs.value(args("reset", "Paul", "contract", "classes", "1"))).isNull()
        assertThat(CitemArgs.value(args("add", "Paul", "contract", "classes", "x"))).isNull()
        assertThat(CitemArgs.value(args("double", "Paul", "contract", "classes", "1"))).isNull()
        assertThat(CitemArgs.value(args())).isNull()
    }

    @Test
    fun removeKeepsTodaysShapes() {
        assertThat(CitemArgs.remove(args("Paul", "contract"))).isEqualTo(RemoveArgs(1, emptyList()))
        assertThat(CitemArgs.remove(args("Paul", "contract", "3"))).isEqualTo(RemoveArgs(3, emptyList()))
        assertThat(CitemArgs.remove(args("Paul"))).isNull()
        assertThat(CitemArgs.remove(args("Paul", "contract", "x"))).isNull()
    }

    @Test
    fun removeReadsARule() {
        assertThat(CitemArgs.remove(args("Paul", "contract", "1", "classes>=5")))
            .isEqualTo(RemoveArgs(1, listOf(Rule("classes", Cmp.GE, 5))))
    }

    @Test
    fun removeReadsSeveralRulesJoinedWithCommas() {
        assertThat(CitemArgs.remove(args("Paul", "contract", "1", "classes>=5,exams=2")))
            .isEqualTo(RemoveArgs(1, listOf(Rule("classes", Cmp.GE, 5), Rule("exams", Cmp.EQ, 2))))
    }

    @Test
    fun removeRejectsABrokenRuleList() {
        assertThat(CitemArgs.remove(args("Paul", "contract", "1", "classes>=5,"))).isNull()
        assertThat(CitemArgs.remove(args("Paul", "contract", "1", ",classes>=5"))).isNull()
        assertThat(CitemArgs.remove(args("Paul", "contract", "1", "classes>=5,exams"))).isNull()
        assertThat(CitemArgs.remove(args("Paul", "contract", "1", "classes>=5,,exams=2"))).isNull()
    }

    @Test
    fun parseRejectsBadRules() {
        assertThat(CitemArgs.remove(args("Paul", "contract", "1", "classes"))).isNull()
        assertThat(CitemArgs.remove(args("Paul", "contract", "classes>=5"))).isNull()
        assertThat(CitemArgs.remove(args("Paul", "contract", "1", "classes>=5", "extra"))).isNull()
    }
}
