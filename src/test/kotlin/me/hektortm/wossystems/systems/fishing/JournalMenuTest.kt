package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.systems.fishing.model.FishHint
import me.hektortm.wossystems.systems.fishing.model.FishHints
import me.hektortm.wossystems.systems.fishing.model.FishingCategory
import me.hektortm.wossystems.systems.fishing.model.FishingItem
import me.hektortm.wossystems.systems.fishing.model.HintKind
import me.hektortm.wossystems.systems.fishing.model.JournalEntry
import me.hektortm.wossystems.systems.fishing.model.Rarity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class JournalMenuTest {

    private fun item(id: String, rarity: Rarity = Rarity.COMMON, category: String = "") =
        FishingItem(id, "citem_$id", rarity, 100, 1, 1, emptyList(), "all", emptyList(), null, null, 0, 0, category)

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

    private val river = FishingCategory("river", "River")
    private val sea = FishingCategory("sea", "Sea")

    private fun summaries(catches: List<FishingItem>, entries: Map<String, JournalEntry> = emptyMap()) =
        JournalMenu.categorySummaries(listOf(sea, river), catches, entries)

    @Test
    fun countsCaughtAndTotalPerCategoryInTheirOrder() {
        val catches = listOf(item("carp", category = "river"), item("pike", category = "river"), item("eel", category = "river"))
        val entries = mapOf("carp" to JournalEntry(3, null), "pike" to JournalEntry(0, null), "gone" to JournalEntry(5, null))

        // the sea has no catches and is listed all the same; every catch has a category, so there is no rest
        assertThat(summaries(catches, entries)).containsExactly(
            JournalMenu.CategorySummary(sea, 0, 0),
            JournalMenu.CategorySummary(river, 1, 3),
        )
    }

    @Test
    fun catchesWithoutAKnownCategoryComeLastAsTheRest() {
        val catches = listOf(item("carp", category = "river"), item("boot"), item("cod", category = "removed"))

        assertThat(summaries(catches, mapOf("cod" to JournalEntry(1, 12.5)))).containsExactly(
            JournalMenu.CategorySummary(sea, 0, 0),
            JournalMenu.CategorySummary(river, 0, 1),
            JournalMenu.CategorySummary(null, 1, 2),
        )
    }

    @Test
    fun aCategoryListsOnlyItsCaughtCatchesByRarityThenId() {
        val catches = listOf(
            item("pike", Rarity.RARE, "river"), item("trout", category = "river"), item("bass", category = "river"),
            item("eel", category = "river"), item("roach", category = "river"), item("shark", category = "sea"),
            item("boot"), item("cod", category = "removed"),
        )
        val entries = listOf("pike", "trout", "bass", "shark", "boot", "cod").associateWith { JournalEntry(1, null) } +
            ("eel" to JournalEntry(0, null))
        fun ids(categoryId: String?) =
            JournalMenu.caughtInCategory(catches, categoryId, setOf("river", "sea"), entries).map { it.id }

        // eel has an entry with 0 caught, roach none: neither is listed
        assertThat(ids("river")).containsExactly("bass", "trout", "pike")
        assertThat(ids("sea")).containsExactly("shark")
        assertThat(ids(null)).containsExactly("boot", "cod")
        assertThat(JournalMenu.caughtInCategory(catches, "river", setOf("river"), emptyMap())).isEmpty()
    }

    @Test
    fun slicesAnyListInItsOwnOrder() {
        val numbers = (46 downTo 1).toList()
        assertThat(JournalMenu.slice(numbers, 0)).hasSize(45).startsWith(46, 45)
        assertThat(JournalMenu.slice(numbers, 1)).containsExactly(1)
        assertThat(JournalMenu.slice(numbers, 2)).isEmpty()
        assertThat(JournalMenu.slice(numbers, -1)).isEmpty()
    }

    @Test
    fun nestedSubcategoriesRollUpCountsAndOrderSubcategoriesBeforeDirectFish() {
        val world = FishingCategory("world", "World Fish")
        val worldRiver = FishingCategory("river", "River Fish", parentId = "world")
        val events = FishingCategory("events", "Event Fish")
        val pirate = FishingCategory("pirate", "Pirate Event", parentId = "events")
        val shore = FishingCategory("shore", "Shore Fish", parentId = "pirate")
        val tree = listOf(world, worldRiver, events, pirate, shore)

        val pirateBoot = item("pirate_boot", Rarity.RARE, "pirate")
        val catches = listOf(
            item("carp", category = "river"),
            pirateBoot,
            item("crab", category = "shore"),
            item("clam", category = "shore"),
        )
        val entries = mapOf(
            "carp" to JournalEntry(2, null),
            "pirate_boot" to JournalEntry(1, null),
            "crab" to JournalEntry(4, 15.0),
        )

        // Root lists only top-level categories with rolled-up descendant counts
        assertThat(JournalMenu.categorySummaries(tree, catches, entries)).containsExactly(
            JournalMenu.CategorySummary(world, 1, 1, subcategoryCount = 1),
            JournalMenu.CategorySummary(events, 2, 3, subcategoryCount = 1),
        )

        // Pirate Event has both a subcategory (Shore Fish) and a direct caught catch (pirate_boot)
        val pirateTiles = JournalMenu.nodeTiles(tree, "pirate", catches, entries)
        assertThat(pirateTiles).containsExactly(
            JournalMenu.TileEntry.CategoryTile(JournalMenu.CategorySummary(shore, 1, 2, subcategoryCount = 0)),
            JournalMenu.TileEntry.CatchTile(pirateBoot),
        )

        // Breadcrumb walks root -> leaf
        assertThat(JournalMenu.breadcrumb(tree, "shore").map { it.id })
            .containsExactly("events", "pirate", "shore")
    }

    @Test
    fun autoCentersSmallCategoryListsInTheMiddleContentRow() {
        val slots = (9..44).toList() // rows 1..4, middle row is row 2 (18..26)
        assertThat(JournalMenu.layoutSlots(slots, 1, center = true)).containsExactly(22)
        assertThat(JournalMenu.layoutSlots(slots, 2, center = true)).containsExactly(21, 23)
        assertThat(JournalMenu.layoutSlots(slots, 3, center = true)).containsExactly(20, 22, 24)
        assertThat(JournalMenu.layoutSlots(slots, 5, center = true)).containsExactly(18, 20, 22, 24, 26)
        assertThat(JournalMenu.layoutSlots(slots, 6, center = true)).containsExactly(19, 20, 21, 22, 23, 24)
        assertThat(JournalMenu.layoutSlots(slots, 10, center = true)).containsExactly(*(9..18).toList().toTypedArray())
        assertThat(JournalMenu.layoutSlots(slots, 2, center = false)).containsExactly(9, 10)
    }

    @Test
    fun computesSummaryStatsForDiscoveredAndTotalFishCaught() {
        val catches = listOf(item("a"), item("b"), item("c"), item("d"))
        val entries = mapOf("a" to JournalEntry(3, null), "b" to JournalEntry(2, 10.0), "c" to JournalEntry(0, null))
        assertThat(JournalMenu.summaryStats(catches, entries))
            .isEqualTo(JournalMenu.SummaryStats(caught = 2, total = 4, percent = 50, totalFishCaught = 5))
    }

    @Test
    fun includesUncaughtCatchesWhenShowUncaughtIsEnabled() {
        val catches = listOf(item("bass", Rarity.COMMON, "river"), item("pike", Rarity.RARE, "river"))
        val entries = mapOf("pike" to JournalEntry(1, null))

        assertThat(JournalMenu.nodeTiles(listOf(river), "river", catches, entries, includeUncaught = false))
            .containsExactly(JournalMenu.TileEntry.CatchTile(catches[1]))
        assertThat(JournalMenu.nodeTiles(listOf(river), "river", catches, entries, includeUncaught = true))
            .containsExactly(JournalMenu.TileEntry.CatchTile(catches[0]), JournalMenu.TileEntry.CatchTile(catches[1]))
    }

    @Test
    fun formatsLocationAndConditionHintsForUncaughtFish() {
        val catch = FishingItem(
            "storm_eel", "citem_eel", Rarity.EPIC, 50, 1, 1, listOf("pirate_cove"), "all", emptyList(),
            null, null, 0, 5, "river",
        )
        val conditions = listOf(
            Condition("is_weather", "rain", ""),
            Condition("time_between", "13000", "23000"),
            Condition("is_in_biome", "minecraft:warm_ocean", ""),
            Condition("has_permission", "wos.secret", ""),
        )

        assertThat(JournalMenu.locationHints(catch, conditions)).containsExactly("Pirate Cove", "Warm Ocean")
        assertThat(JournalMenu.conditionHints(catch, conditions, levelsOn = true, includeBiome = false))
            .containsExactly("Fishing Lv. 5+", "Raining", "Nighttime", "Special requirement")
        assertThat(JournalMenu.conditionHints(catch, conditions, levelsOn = false, includeBiome = true))
            .containsExactly("Raining", "Nighttime", "Biome: Warm Ocean", "Special requirement")
        assertThat(JournalMenu.describeTimeRange(0, 12000)).isEqualTo("Daytime")
        assertThat(JournalMenu.describeTimeRange(14000, 18000)).isEqualTo("20:00–00:00")
    }

    @Test
    fun resolvesPerFishUncaughtHintsRespectingDefaultsUnlockConditionsAndHandWrittenText() {
        val conds = listOf(Condition("is_weather", "rain", ""), Condition("time_between", "13000", "23000"))

        // Everything off by default -> empty lore
        val plain = item("plain")
        assertThat(
            JournalMenu.resolveUncaughtHints(
                plain, conds, false, "§7Rarity: §7Common", "§7Location: §f%location%", "§7Location: §fEverywhere",
                "§7Conditions: §f%conditions%", isUnlocked = { true },
            ),
        ).isEmpty()

        // Enabled hints gated by unlock predicate + hand-written override + custom multi-line hint
        val richFish = FishingItem(
            "storm_eel", "citem_eel", Rarity.EPIC, 50, 1, 1, listOf("pirate_cove"), "all", emptyList(),
            null, null, 0, 5, "river",
            hints = FishHints(
                rarity = FishHint(enabled = true),
                location = FishHint(enabled = true, text = "&7Lurks near &ePirate Cove"),
                conditions = FishHint(enabled = true),
                custom = FishHint(enabled = true, text = "&7Line one\n&7Line two"),
            ),
        )

        // Only rarity & location unlocked; conditions & custom locked
        val partial = JournalMenu.resolveUncaughtHints(
            richFish, conds, true, "§7Rarity: §5Epic", "§7Location: §f%location%", "§7Location: §fEverywhere",
            "§7Conditions: §f%conditions%", isUnlocked = { it == HintKind.RARITY || it == HintKind.LOCATION },
        )
        assertThat(partial).containsExactly(
            JournalMenu.HintLine("§7Rarity: §5Epic", rich = false),
            JournalMenu.HintLine("&7Lurks near &ePirate Cove", rich = true),
        )

        // All unlocked -> auto conditions + custom lines appear too
        val full = JournalMenu.resolveUncaughtHints(
            richFish, conds, true, "§7Rarity: §5Epic", "§7Location: §f%location%", "§7Location: §fEverywhere",
            "§7Conditions: §f%conditions%", isUnlocked = { true },
        )
        assertThat(full).containsExactly(
            JournalMenu.HintLine("§7Rarity: §5Epic", rich = false),
            JournalMenu.HintLine("&7Lurks near &ePirate Cove", rich = true),
            JournalMenu.HintLine("§7Conditions: §fFishing Lv. 5+, Raining, Nighttime", rich = false),
            JournalMenu.HintLine("&7Line one", rich = true),
            JournalMenu.HintLine("&7Line two", rich = true),
        )
    }
}
