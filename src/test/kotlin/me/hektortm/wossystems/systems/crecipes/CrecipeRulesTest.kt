package me.hektortm.wossystems.systems.crecipes

import me.hektortm.wossystems.systems.crecipes.model.Crecipe
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Unit tests for [CrecipeRules]: conditions, matching a grid, complete recipes, keys and commands. */
class CrecipeRulesTest {

    // ── conditions ─────────────────────────────────────────────────────────────

    @Test
    fun aRecipeWithoutConditionsIsAlwaysAllowed() {
        assertThat(CrecipeRules.allowed("all", 0, 0)).isTrue()
        assertThat(CrecipeRules.allowed(null, 0, 0)).isTrue()
    }

    @Test
    fun allNeedsEveryConditionAndOneNeedsAny() {
        assertThat(CrecipeRules.allowed("all", 2, 2)).isTrue()
        assertThat(CrecipeRules.allowed("all", 2, 1)).isFalse()
        assertThat(CrecipeRules.allowed(null, 2, 1)).isFalse()
        assertThat(CrecipeRules.allowed("one", 2, 1)).isTrue()
        assertThat(CrecipeRules.allowed("ONE", 2, 0)).isFalse()
    }

    // ── shaped ─────────────────────────────────────────────────────────────────

    @Test
    fun aShapeLosesItsEmptySides() {
        val shape = CrecipeRules.shape(WAND)
        assertThat(shape.width).isEqualTo(1)
        assertThat(shape.height).isEqualTo(2)
        assertThat(shape.at(0, 1).keys).containsExactly(STICK, ROD)
        assertThat(CrecipeRules.shape(List(9) { NONE }).width).isZero()
    }

    @Test
    fun aShapedRecipeFitsAnywhereInTheTable() {
        assertThat(CrecipeRules.matchesShaped(WAND, grid(GEM, null, null, STICK, null, null, null, null, null), 3)).isTrue()
        assertThat(CrecipeRules.matchesShaped(WAND, grid(null, null, null, null, null, GEM, null, null, STICK), 3)).isTrue()
    }

    @Test
    fun aSmallShapedRecipeFitsTheInventoryGrid() {
        assertThat(CrecipeRules.matchesShaped(WAND, grid(null, GEM, null, ROD), 2)).isTrue()
        assertThat(CrecipeRules.matchesShaped(WAND, grid(GEM, ROD, null, null), 2)).isFalse()
    }

    @Test
    fun aSlotTakesAnyOfItsAlternativesAndNothingElse() {
        assertThat(CrecipeRules.matchesShaped(WAND, grid(GEM, null, null, ROD, null, null, null, null, null), 3)).isTrue()
        assertThat(CrecipeRules.matchesShaped(WAND, grid(GEM, null, null, "item:BLAZE_ROD", null, null, null, null, null), 3)).isFalse()
        // A custom item made from a stick is not a stick.
        assertThat(CrecipeRules.matchesShaped(WAND, grid(GEM, null, null, "citem:fancy_stick", null, null, null, null, null), 3)).isFalse()
    }

    @Test
    fun anExtraItemOrAMissingOneIsNoMatch() {
        assertThat(CrecipeRules.matchesShaped(WAND, grid(GEM, null, STICK, STICK, null, null, null, null, null), 3)).isFalse()
        assertThat(CrecipeRules.matchesShaped(WAND, grid(GEM, null, null, null, null, null, null, null, null), 3)).isFalse()
        assertThat(CrecipeRules.matchesShaped(WAND, grid(null, null, null, null, null, null, null, null, null), 3)).isFalse()
        assertThat(CrecipeRules.matchesShaped(WAND, grid(STICK, null, null, GEM, null, null, null, null, null), 3)).isFalse()
    }

    @Test
    fun aShapedRecipeAlsoMatchesMirrored() {
        assertThat(CrecipeRules.matchesShaped(KEY, grid(null, null, null, GEM, STICK, null, null, null, null), 3)).isTrue()
        assertThat(CrecipeRules.matchesShaped(KEY, grid(null, null, null, null, STICK, GEM, null, null, null), 3)).isTrue()
        assertThat(CrecipeRules.matchesShaped(KEY, grid(GEM, null, null, STICK, null, null, null, null, null), 3)).isFalse()
    }

    // ── shapeless ──────────────────────────────────────────────────────────────

    @Test
    fun aShapelessRecipeTakesItsItemsInAnyOrder() {
        val mix = listOf(slot(GEM), slot(STICK), slot(STICK))
        assertThat(CrecipeRules.matchesShapeless(mix, grid(STICK, null, GEM, null, STICK, null, null, null, null))).isTrue()
        assertThat(CrecipeRules.matchesShapeless(mix, grid(STICK, GEM, null, null))).isFalse()
        assertThat(CrecipeRules.matchesShapeless(mix, grid(STICK, GEM, STICK, STICK))).isFalse()
        assertThat(CrecipeRules.matchesShapeless(mix, grid(GEM, GEM, STICK, null))).isFalse()
        assertThat(CrecipeRules.matchesShapeless(listOf(), grid(null, null, null, null))).isFalse()
    }

    @Test
    fun alternativesAreSharedOutSoEverySlotGetsAnItem() {
        // The first slot would take the stick, leaving nothing for the second: the rod has to go first.
        val mix = listOf(slot(STICK, ROD), slot(STICK))
        assertThat(CrecipeRules.matchesShapeless(mix, grid(STICK, ROD, null, null))).isTrue()
        assertThat(CrecipeRules.matchesShapeless(mix, grid(ROD, STICK, null, null))).isTrue()
        assertThat(CrecipeRules.matchesShapeless(mix, grid(ROD, ROD, null, null))).isFalse()
    }

    // ── smithing ───────────────────────────────────────────────────────────────

    @Test
    fun smithingWantsEachSlotAndNothingInAnEmptyOne() {
        val upgrade = listOf(NONE, slot(ROD), slot(GEM))
        assertThat(CrecipeRules.matchesSmithing(upgrade, grid(null, ROD, GEM))).isTrue()
        assertThat(CrecipeRules.matchesSmithing(upgrade, grid(STICK, ROD, GEM))).isFalse()
        assertThat(CrecipeRules.matchesSmithing(upgrade, grid(null, ROD, null))).isFalse()
        assertThat(CrecipeRules.matchesSmithing(upgrade, grid(null, GEM, ROD))).isFalse()
    }

    // ── finding, complete recipes ──────────────────────────────────────────────

    @Test
    fun theFirstRecipeInOrderWins() {
        val first = recipe("a", Crecipe.SHAPED, WAND, "wand", listOf())
        val second = recipe("b", Crecipe.SHAPELESS, listOf(slot(GEM), slot(STICK)), "other", listOf())
        val placed = grid(GEM, null, null, STICK, null, null, null, null, null)
        assertThat(CrecipeRules.findCrafting(listOf(first, second), placed, 3)).isSameAs(first)
        assertThat(CrecipeRules.findCrafting(listOf(second, first), placed, 3)).isSameAs(second)
        assertThat(CrecipeRules.findCrafting(listOf(first, second), grid(GEM, null, null, null), 2)).isNull()
    }

    @Test
    fun aHalfBuiltRecipeHasAProblem() {
        val nine = List(9) { NONE }
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.SHAPED, WAND, "wand", listOf()))).isNull()
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.SHAPED, WAND, " ", listOf()))).contains("result")
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.SHAPED, nine, "wand", listOf()))).contains("ingredients")
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.SHAPELESS, listOf(), "wand", listOf()))).isNotNull()
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.SHAPELESS, listOf(slot(GEM), NONE), "wand", listOf()))).contains("empty")
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.COOKING, listOf(slot(GEM)), "wand", listOf("smoker")))).isNull()
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.COOKING, listOf(slot(GEM)), "wand", listOf()))).contains("station")
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.COOKING, listOf(NONE), "wand", listOf("smoker")))).isNotNull()
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.SMITHING, listOf(NONE, slot(ROD), slot(GEM)), "wand", listOf()))).isNull()
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.SMITHING, listOf(slot(GEM), NONE, slot(GEM)), "wand", listOf()))).contains("base")
        assertThat(CrecipeRules.problem(recipe("a", Crecipe.SMITHING, listOf(NONE, slot(ROD), NONE), "wand", listOf()))).contains("template")
        assertThat(CrecipeRules.problem(recipe("a", "brewing", listOf(), "wand", listOf()))).contains("unknown")
    }

    @Test
    fun recipesWithTheSameIngredientsHaveTheSameLayout() {
        val moved = listOf(
            NONE, NONE, NONE,
            NONE, slot(GEM), NONE,
            NONE, slot(ROD, STICK), NONE,
        )
        val wand = recipe("a", Crecipe.SHAPED, WAND, "wand", listOf())
        assertThat(CrecipeRules.layout(recipe("b", Crecipe.SHAPED, moved, "x", listOf()))).isEqualTo(CrecipeRules.layout(wand))
        assertThat(CrecipeRules.layout(recipe("c", Crecipe.SHAPED, KEY, "x", listOf()))).isNotEqualTo(CrecipeRules.layout(wand))

        val loose = recipe("d", Crecipe.SHAPELESS, listOf(slot(GEM), slot(STICK)), "x", listOf())
        val looseTurned = recipe("e", Crecipe.SHAPELESS, listOf(slot(STICK), slot(GEM)), "x", listOf())
        assertThat(CrecipeRules.layout(loose)).isEqualTo(CrecipeRules.layout(looseTurned)).isNotEqualTo(CrecipeRules.layout(wand))
    }

    // ── keys, commands, numbers ────────────────────────────────────────────────

    @Test
    fun aRecipeIdBecomesAServerKey() {
        assertThat(CrecipeRules.keyName("fire_wand", null)).isEqualTo("crecipe/fire_wand")
        assertThat(CrecipeRules.keyName("Fire Wand!", "smoker")).isEqualTo("crecipe/fire_wand_/smoker")
        assertThat(Crecipe.Item("item", "stick").key()).isEqualTo(STICK)
        assertThat(Crecipe.Item("citem", "Rod").key()).isEqualTo("citem:Rod")
    }

    @Test
    fun theCommandsKnowHowManyWereCrafted() {
        assertThat(CrecipeRules.fill(listOf("send_message You made {crafted}", "say hi"), 12))
            .containsExactly("send_message You made 12", "say hi")
    }

    @Test
    fun aCookTimeInSecondsBecomesTicks() {
        assertThat(CrecipeRules.ticks(10.0)).isEqualTo(200)
        assertThat(CrecipeRules.ticks(0.5)).isEqualTo(10)
        assertThat(CrecipeRules.ticks(0.01)).isEqualTo(1)
        assertThat(CrecipeRules.ticks(0.0)).isEqualTo(200)
        assertThat(CrecipeRules.ticks(-3.0)).isEqualTo(200)
    }

    @Test
    fun aClickCountsWhatItAddedAndADropCountsAsOneCraft() {
        assertThat(CrecipeRules.crafted(3, 15, false, 4)).isEqualTo(12)
        assertThat(CrecipeRules.crafted(3, 3, false, 4)).isZero()
        assertThat(CrecipeRules.crafted(3, 3, true, 4)).isEqualTo(4)
    }

    private companion object {
        const val STICK = "item:STICK"
        const val ROD = "citem:rod"
        const val GEM = "citem:gem"

        /** A slot from keys like `item:STICK` / `citem:rod`; no keys: an empty slot. */
        fun slot(vararg keys: String): Crecipe.Slot =
            Crecipe.Slot.of(keys.map { key -> key.split(":", limit = 2).let { Crecipe.Item(it[0], it[1]) } })

        val NONE = slot()

        fun grid(vararg keys: String?): List<String?> = keys.toList()

        fun recipe(id: String, type: String, slots: List<Crecipe.Slot>, result: String, stations: List<String>): Crecipe =
            Crecipe(id, type, slots, Crecipe.Item("citem", result), 1, "misc", "all", listOf(), Crecipe.Cooking(stations, 0f, 200), false)

        /** A gem above a stick, drawn in the top left corner of the 3x3 grid. */
        val WAND = listOf(
            slot(GEM), NONE, NONE,
            slot(STICK, ROD), NONE, NONE,
            NONE, NONE, NONE,
        )

        /** A gem with a stick to its right, on the top row. */
        val KEY = listOf(
            slot(GEM), slot(STICK), NONE,
            NONE, NONE, NONE,
            NONE, NONE, NONE,
        )
    }
}
