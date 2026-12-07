package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.model.SpellCatalog
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** One cast's budget shared by all its nodes (more-nodes spec §3.4, §5). */
class CastBudgetTest {

    private fun budget() = CastBudget(SpellCatalog.Limits(10, 4, 20, 16, 8, 20, 4, 500, 64, 16, 200, 2, 64))

    @Test
    fun runsCapped() {
        val b = budget()
        repeat(500) { assertThat(b.run()).isTrue() }
        assertThat(b.run()).isFalse()
    }

    @Test
    fun itemsPartial() {
        val b = budget()
        assertThat(b.itemsTaken(60)).isEqualTo(60)
        assertThat(b.itemsTaken(8)).isEqualTo(4)
        assertThat(b.items(1)).isFalse()
    }

    @Test
    fun displaysAndFakeBlocks() {
        val b = budget()
        repeat(16) { assertThat(b.display()).isTrue() }
        assertThat(b.display()).isFalse()
        assertThat(b.fakeBlocks(150)).isEqualTo(150)
        assertThat(b.fakeBlocks(100)).isEqualTo(50)
        assertThat(b.fakeBlocks(1)).isZero()
    }

    @Test
    fun warnsOnce() {
        val b = budget()
        assertThat(b.firstOver()).isTrue()
        assertThat(b.firstOver()).isFalse()
    }
}
