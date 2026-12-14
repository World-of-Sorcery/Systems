package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.systems.fishing.model.FishingItem
import me.hektortm.wossystems.systems.fishing.model.Rarity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.random.Random

class FishingRulesTest {

    private fun item(
        id: String = "fish",
        rarity: Rarity = Rarity.COMMON,
        weight: Int = 100,
        regions: List<String> = emptyList(),
        sizeMin: Double? = null,
        sizeMax: Double? = null,
        amountMin: Int = 1,
        amountMax: Int = 1,
    ) = FishingItem(id, "citem_$id", rarity, weight, amountMin, amountMax, regions, "all", emptyList(), sizeMin, sizeMax, 0, 0)

    @Test
    fun regionMatchesAnyPlayerRegion() {
        val pond = item(regions = listOf("pond"))
        assertThat(FishingRules.inRegions(pond, listOf("town", "pond"))).isTrue()
        assertThat(FishingRules.inRegions(pond, listOf("Town", "POND"))).isTrue()
        assertThat(FishingRules.inRegions(pond, listOf("town"))).isFalse()
        assertThat(FishingRules.inRegions(pond, emptyList())).isFalse()
        assertThat(FishingRules.inRegions(item(regions = emptyList()), listOf("town"))).isTrue()
    }

    @Test
    fun luckBoostsRareAndUp() {
        assertThat(FishingRules.weight(item(rarity = Rarity.COMMON), 50.0)).isEqualTo(100.0)
        assertThat(FishingRules.weight(item(rarity = Rarity.UNCOMMON), 50.0)).isEqualTo(100.0)
        assertThat(FishingRules.weight(item(rarity = Rarity.RARE), 50.0)).isEqualTo(150.0)
        assertThat(FishingRules.weight(item(rarity = Rarity.MYTHIC), 50.0)).isEqualTo(150.0)
        assertThat(FishingRules.weight(item(rarity = Rarity.RARE), 0.0)).isEqualTo(100.0)
        assertThat(FishingRules.weight(item(rarity = Rarity.RARE), -20.0)).isEqualTo(100.0)
    }

    @Test
    fun luckFromRod() {
        assertThat(FishingRules.luck(20L, 3)).isEqualTo(50.0)
        assertThat(FishingRules.luck(null, 0)).isEqualTo(0.0)
        assertThat(FishingRules.luck(null, 2)).isEqualTo(20.0)
    }

    @Test
    fun pickByWeight() {
        val a = item("a")
        val b = item("b")
        val pool = listOf(a to 1.0, b to 3.0)
        assertThat(FishingRules.pick(pool, 0.2)).isSameAs(a)
        assertThat(FishingRules.pick(pool, 0.3)).isSameAs(b)
        assertThat(FishingRules.pick(pool, 0.0)).isSameAs(a)
        assertThat(FishingRules.pick(pool, 0.999999)).isSameAs(b)
    }

    @Test
    fun pickEmptyIsNull() {
        assertThat(FishingRules.pick(emptyList(), 0.5)).isNull()
        assertThat(FishingRules.pick(listOf(item() to 0.0), 0.5)).isNull()
    }

    @Test
    fun chancesArePercents() {
        val chances = FishingRules.chances(listOf(item("a") to 1.0, item("b") to 3.0))
        assertThat(chances["a"]).isEqualTo(25.0)
        assertThat(chances["b"]).isEqualTo(75.0)
        assertThat(FishingRules.chances(emptyList())).isEmpty()
    }

    @Test
    fun levelFromXp() {
        val levels = listOf(100, 200)
        assertThat(FishingRules.level(0, levels)).isEqualTo(1)
        assertThat(FishingRules.level(99, levels)).isEqualTo(1)
        assertThat(FishingRules.level(100, levels)).isEqualTo(2)
        assertThat(FishingRules.level(299, levels)).isEqualTo(2)
        assertThat(FishingRules.level(300, levels)).isEqualTo(3)
        assertThat(FishingRules.level(10_000, levels)).isEqualTo(3)
    }

    @Test
    fun levelsGainedListsEachLevelOnce() {
        assertThat(FishingRules.levelsGained(50, 350, listOf(100, 200))).containsExactly(2, 3)
        assertThat(FishingRules.levelsGained(120, 150, listOf(100, 200))).isEmpty()
        assertThat(FishingRules.levelsGained(0, 100, listOf(100, 200))).containsExactly(2)
        assertThat(FishingRules.levelsGained(50, 350, emptyList())).isEmpty()
        // a capped stat that did not grow, or went down, gains nothing
        assertThat(FishingRules.levelsGained(300, 300, listOf(100, 200))).isEmpty()
        assertThat(FishingRules.levelsGained(350, 50, listOf(100, 200))).isEmpty()
    }

    @Test
    fun levelWithEmptyListIsOne() {
        assertThat(FishingRules.level(0, emptyList())).isEqualTo(1)
        assertThat(FishingRules.level(1_000_000, emptyList())).isEqualTo(1)
    }

    @Test
    fun rarityUnknownIsCommon() {
        assertThat(Rarity.of("shiny")).isEqualTo(Rarity.COMMON)
        assertThat(Rarity.of(null)).isEqualTo(Rarity.COMMON)
        assertThat(Rarity.of("")).isEqualTo(Rarity.COMMON)
        assertThat(Rarity.of("  Mythic ")).isEqualTo(Rarity.MYTHIC)
        assertThat(Rarity.of("epic")).isEqualTo(Rarity.EPIC)
    }

    @Test
    fun sizeOneDecimalInRange() {
        val fish = item(sizeMin = 10.0, sizeMax = 20.0)
        val random = Random(42)
        repeat(1000) {
            val x = FishingRules.rollSize(fish, random)!!
            assertThat(x).isBetween(10.0, 20.0)
            assertThat(abs(x * 10 - (x * 10).roundToLong())).isLessThan(1e-9)
        }
        assertThat(FishingRules.rollSize(item(), random)).isNull()
    }

    @Test
    fun amountIsInsideTheRange() {
        val fish = item(amountMin = 2, amountMax = 4)
        val random = Random(7)
        val seen = (1..500).map { FishingRules.rollAmount(fish, random) }.toSet()
        assertThat(seen).containsExactlyInAnyOrder(2, 3, 4)
    }

    @Test
    fun fillPlaceholders() {
        assertThat(FishingRules.fill(listOf("give {amount} {size}"), 3, null)).containsExactly("give 3 ")
        assertThat(FishingRules.fill(listOf("say {size} cm x{amount}"), 2, 12.5)).containsExactly("say 12.5 cm x2")
    }

    private fun pool(
        items: List<FishingItem>,
        regions: List<String> = emptyList(),
        level: Int = 1,
        levelsOn: Boolean = false,
        exists: (String) -> Boolean = { true },
        conditionsMet: (FishingItem) -> Boolean = { true },
        luck: Double = 0.0,
    ) = FishingRules.pool(items, regions, level, levelsOn, exists, conditionsMet, luck)

    @Test
    fun pickIgnoresMissingItems() {
        val here = item("here")
        val gone = item("gone", weight = 1_000_000)
        val pool = pool(listOf(gone, here), exists = { it == "citem_here" })

        assertThat(pool.map { it.first.id }).containsExactly("here")
        for (roll in listOf(0.0, 0.5, 0.999999)) assertThat(FishingRules.pick(pool, roll)).isSameAs(here)
    }

    @Test
    fun emptyPoolUsesNothingSetting() {
        // every catch left out (its item was deleted, or a condition fails) -> nothing to pick
        val items = listOf(item("a"), item("b"))
        val empty = pool(items, exists = { false })
        assertThat(empty).isEmpty()
        assertThat(FishingRules.pick(empty, 0.5)).isNull()
        assertThat(pool(items, conditionsMet = { false })).isEmpty()
        assertThat(pool(emptyList())).isEmpty()
        // ... and the setting decides what happens then
        assertThat(FishingRules.emptyAction("message")).isEqualTo(FishingRules.EmptyAction.MESSAGE)
        assertThat(FishingRules.emptyAction("vanilla")).isEqualTo(FishingRules.EmptyAction.VANILLA)
        assertThat(FishingRules.emptyAction(" Vanilla ")).isEqualTo(FishingRules.EmptyAction.VANILLA)
        assertThat(FishingRules.emptyAction("")).isEqualTo(FishingRules.EmptyAction.MESSAGE)
        assertThat(FishingRules.emptyAction("what")).isEqualTo(FishingRules.EmptyAction.MESSAGE)
    }

    @Test
    fun poolFiltersByRegionLevelAndConditions() {
        val everywhere = item("everywhere")
        val pond = item("pond", regions = listOf("pond"))
        val lvl = FishingItem("lvl", "citem_lvl", Rarity.COMMON, 10, 1, 1, emptyList(), "all", emptyList(), null, null, 0, 5)
        val cond = item("cond")
        val items = listOf(everywhere, pond, lvl, cond)

        // a player in town and pond (overlapping regions): the pond catch qualifies
        assertThat(pool(items, regions = listOf("town", "pond")).map { it.first.id })
            .containsExactly("everywhere", "pond", "lvl", "cond")
        assertThat(pool(items, regions = listOf("town")).map { it.first.id }).containsExactly("everywhere", "lvl", "cond")
        // the level only counts while levels are on
        assertThat(pool(items, level = 1, levelsOn = true).map { it.first.id }).containsExactly("everywhere", "cond")
        assertThat(pool(items, level = 5, levelsOn = true).map { it.first.id }).containsExactly("everywhere", "lvl", "cond")
        assertThat(pool(items, level = 1, levelsOn = false).map { it.first.id }).containsExactly("everywhere", "lvl", "cond")
        assertThat(pool(items, conditionsMet = { it.id != "cond" }).map { it.first.id }).containsExactly("everywhere", "lvl")
    }

    @Test
    fun poolWeightsCarryTheLuck() {
        val common = item("c", Rarity.COMMON, 100)
        val rare = item("r", Rarity.RARE, 100)
        assertThat(pool(listOf(common, rare), luck = 50.0).map { it.second }).containsExactly(100.0, 150.0)
        assertThat(pool(listOf(common, rare), luck = 0.0).map { it.second }).containsExactly(100.0, 100.0)
    }

    @Test
    fun whyACatchIsLeftOut() {
        val pond = item("pond", regions = listOf("pond"))
        assertThat(FishingRules.leftOut(pond, listOf("town"), 1, false) { true }).isEqualTo(FishingRules.LeftOut.REGION)
        assertThat(FishingRules.leftOut(pond, listOf("pond"), 1, false) { false }).isEqualTo(FishingRules.LeftOut.NO_ITEM)
        assertThat(FishingRules.leftOut(pond, listOf("pond"), 1, false) { true }).isNull()
        val lvl = FishingItem("lvl", "c", Rarity.COMMON, 1, 1, 1, emptyList(), "all", emptyList(), null, null, 0, 4)
        assertThat(FishingRules.leftOut(lvl, emptyList(), 3, true) { true }).isEqualTo(FishingRules.LeftOut.LEVEL)
        assertThat(FishingRules.leftOut(lvl, emptyList(), 3, false) { true }).isNull()
    }

    @Test
    fun textHelpers() {
        assertThat(FishingRules.sizeText(12.0)).isEqualTo("12.0")
        assertThat(FishingRules.sizeText(7.25)).isEqualTo("7.3")
        assertThat(FishingRules.colorOf("§6Legendary")).isEqualTo("§6")
        assertThat(FishingRules.colorOf("§l§6Legendary")).isEqualTo("§l§6")
        assertThat(FishingRules.colorOf("Plain")).isEmpty()
        assertThat(FishingRules.colorOf("")).isEmpty()
        assertThat(FishingRules.colorOf("§")).isEmpty()
    }

    @Test
    fun eventRegionPrefersCatchRegion() {
        assertThat(FishingRules.eventRegion(item(regions = listOf("pond")), listOf("town", "pond"))).isEqualTo("pond")
        assertThat(FishingRules.eventRegion(item(regions = emptyList()), listOf("town", "pond"))).isEqualTo("town")
        assertThat(FishingRules.eventRegion(item(regions = listOf("pond")), emptyList())).isEqualTo("")
    }
}
