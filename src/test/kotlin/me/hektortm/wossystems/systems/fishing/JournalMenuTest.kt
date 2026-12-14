package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.systems.fishing.model.FishingItem
import me.hektortm.wossystems.systems.fishing.model.Rarity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class JournalMenuTest {

    private fun item(id: String, rarity: Rarity = Rarity.COMMON) =
        FishingItem(id, "citem_$id", rarity, 100, 1, 1, emptyList(), "all", emptyList(), null, null, 0, 0)

    @Test
    fun sortsByRarityThenId() {
        val items = listOf(
            item("pike", Rarity.RARE), item("trout"), item("bass"), item("koi", Rarity.MYTHIC),
            item("cod", Rarity.UNCOMMON), item("ayu", Rarity.RARE),
        )
        assertThat(JournalMenu.page(items, 0).map { it.id })
            .containsExactly("bass", "trout", "cod", "ayu", "pike", "koi")
    }

    @Test
    fun pagesOf45() {
        val items = (1..46).map { item("fish%02d".format(it)) }
        assertThat(JournalMenu.pages(items.size)).isEqualTo(2)
        assertThat(JournalMenu.page(items, 0)).hasSize(45)
        assertThat(JournalMenu.page(items, 1).map { it.id }).containsExactly("fish46")
        assertThat(JournalMenu.page(items, 2)).isEmpty()
        assertThat(JournalMenu.page(items, -1)).isEmpty()
    }

    @Test
    fun pageCountRoundsUpAndIsAtLeastOne() {
        assertThat(JournalMenu.pages(0)).isEqualTo(1)
        assertThat(JournalMenu.pages(1)).isEqualTo(1)
        assertThat(JournalMenu.pages(45)).isEqualTo(1)
        assertThat(JournalMenu.pages(46)).isEqualTo(2)
        assertThat(JournalMenu.pages(91)).isEqualTo(3)
    }

    @Test
    fun arrowsOnlyWhereThereIsAPage() {
        assertThat(JournalMenu.hasPrevious(0)).isFalse()
        assertThat(JournalMenu.hasPrevious(1)).isTrue()
        assertThat(JournalMenu.hasNext(0, 1)).isFalse()
        assertThat(JournalMenu.hasNext(0, 2)).isTrue()
        assertThat(JournalMenu.hasNext(1, 2)).isFalse()
    }

    @Test
    fun clampsAPageIntoTheRange() {
        assertThat(JournalMenu.clamp(-3, 2)).isEqualTo(0)
        assertThat(JournalMenu.clamp(5, 2)).isEqualTo(1)
        assertThat(JournalMenu.clamp(1, 2)).isEqualTo(1)
    }
}
