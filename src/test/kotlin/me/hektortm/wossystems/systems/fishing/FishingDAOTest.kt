package me.hektortm.wossystems.systems.fishing

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.systems.fishing.model.FishHint
import me.hektortm.wossystems.systems.fishing.model.FishHints
import me.hektortm.wossystems.systems.fishing.model.FishingCategory
import me.hektortm.wossystems.systems.fishing.model.FishingSettings
import me.hektortm.wossystems.systems.fishing.model.JournalAppearance
import me.hektortm.wossystems.systems.fishing.model.JournalIcon
import me.hektortm.wossystems.systems.fishing.model.Rarity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class FishingDAOTest {

    @Test
    fun mapsTree() {
        val item = FishingDAO.mapItem(
            obj(
                """
            {"id": "pike", "citem_id": "fish_pike", "rarity": "Epic", "weight": 40, "amount_min": 2, "amount_max": 5,
             "regions": ["pond", "lake"], "matchtype": "one", "commands": "[\"say {amount}\", \"give {size}\"]",
             "size_min": 10.5, "size_max": 30, "xp": 25, "min_level": 3, "stage": "backend",
             "conditions": []}
                """,
            ),
        )

        assertThat(item.id).isEqualTo("pike")
        assertThat(item.citem).isEqualTo("fish_pike")
        assertThat(item.rarity).isEqualTo(Rarity.EPIC)
        assertThat(item.weight).isEqualTo(40)
        assertThat(item.amountMin).isEqualTo(2)
        assertThat(item.amountMax).isEqualTo(5)
        assertThat(item.regions).containsExactly("pond", "lake")
        assertThat(item.matchtype).isEqualTo("one")
        assertThat(item.commands).containsExactly("say {amount}", "give {size}")
        assertThat(item.sizeMin).isEqualTo(10.5)
        assertThat(item.sizeMax).isEqualTo(30.0)
        assertThat(item.xp).isEqualTo(25)
        assertThat(item.minLevel).isEqualTo(3)
    }

    @Test
    fun missingFieldsTakeDefaults() {
        val item = FishingDAO.mapItem(obj("""{"id": "carp", "citem_id": "fish_carp"}"""))

        assertThat(item.rarity).isEqualTo(Rarity.COMMON)
        assertThat(item.weight).isEqualTo(1)
        assertThat(item.amountMin).isEqualTo(1)
        assertThat(item.amountMax).isEqualTo(1)
        assertThat(item.regions).isEmpty()
        assertThat(item.matchtype).isEqualTo("all")
        assertThat(item.commands).isEmpty()
        assertThat(item.sizeMin).isNull()
        assertThat(item.sizeMax).isNull()
        assertThat(item.xp).isEqualTo(0)
        assertThat(item.minLevel).isEqualTo(0)
    }

    @Test
    fun nullCommandsTextAndOddValuesAreTolerated() {
        // the commands column is TEXT: "null", a plain word or an object is not a list
        assertThat(FishingDAO.mapItem(obj("""{"id": "a", "commands": "null"}""")).commands).isEmpty()
        assertThat(FishingDAO.mapItem(obj("""{"id": "a", "commands": null}""")).commands).isEmpty()
        assertThat(FishingDAO.mapItem(obj("""{"id": "a", "commands": "say hi"}""")).commands).isEmpty()
        assertThat(FishingDAO.mapItem(obj("""{"id": "a", "commands": "{\"x\": 1}"}""")).commands).isEmpty()
        assertThat(FishingDAO.mapItem(obj("""{"id": "a", "commands": ["say a"]}""")).commands).containsExactly("say a")
        // blank regions are dropped, a weight below 1 is raised, a half size range is no size
        val odd = FishingDAO.mapItem(obj("""{"id": "a", "regions": [" pond ", ""], "weight": 0, "size_min": 5}"""))
        assertThat(odd.regions).containsExactly("pond")
        assertThat(odd.weight).isEqualTo(1)
        assertThat(odd.sizeMin).isNull()
        assertThat(odd.sizeMax).isNull()
    }

    @Test
    fun mapsSettingsDefaults() {
        val s = FishingSettings.parse(JsonObject())

        assertThat(s).isEqualTo(FishingSettings())
        assertThat(s.nothing).isEqualTo("message")
        assertThat(s.vanillaXp).isFalse()
        assertThat(s.catchStat).isEmpty()
        assertThat(s.xpStat).isEmpty()
        assertThat(s.levels).containsExactly(100, 200, 350, 550, 800)
        assertThat(s.announceFrom).isEqualTo(Rarity.LEGENDARY)
        assertThat(s.luckKey).isEqualTo("fishing_luck")
        assertThat(s.levelsOn).isFalse()
    }

    @Test
    fun mapsSettingsValues() {
        val s = FishingSettings.parse(
            obj(
                """
            {"nothing": "Vanilla", "vanilla_xp": true, "catch_stat": "fish_caught", "xp_stat": "fish_xp",
             "levels": [50, 75], "announce_from": "EPIC", "luck_key": "luck"}
                """,
            ),
        )

        assertThat(s.nothing).isEqualTo("vanilla")
        assertThat(s.vanillaXp).isTrue()
        assertThat(s.catchStat).isEqualTo("fish_caught")
        assertThat(s.xpStat).isEqualTo("fish_xp")
        assertThat(s.levels).containsExactly(50, 75)
        assertThat(s.announceFrom).isEqualTo(Rarity.EPIC)
        assertThat(s.luckKey).isEqualTo("luck")
        assertThat(s.levelsOn).isTrue()
    }

    @Test
    fun settingsAnnounceBlankMeansNeverAndEmptyLevelsStayEmpty() {
        val s = FishingSettings.parse(obj("""{"announce_from": "", "levels": []}"""))
        assertThat(s.announceFrom).isNull()
        assertThat(s.levels).isEmpty()
        // an unknown rarity keeps the default instead of announcing everything
        assertThat(FishingSettings.parse(obj("""{"announce_from": "shiny"}""")).announceFrom).isEqualTo(Rarity.LEGENDARY)
        // nonsense levels (zero, text) are dropped
        assertThat(FishingSettings.parse(obj("""{"levels": [10, 0, "x", -5, 20]}""")).levels).containsExactly(10, 20)
    }

    @Test
    fun mapsTheCategory() {
        assertThat(FishingDAO.mapItem(obj("""{"id": "a", "category": " River "}""")).category).isEqualTo("river")
        // an API without the column, a null and an empty text: no category
        assertThat(FishingDAO.mapItem(obj("""{"id": "a"}""")).category).isEmpty()
        assertThat(FishingDAO.mapItem(obj("""{"id": "a", "category": null}""")).category).isEmpty()
        assertThat(FishingDAO.mapItem(obj("""{"id": "a", "category": ""}""")).category).isEmpty()
    }

    @Test
    fun mapsSettingsCategoriesInOrder() {
        val s = FishingSettings.parse(
            obj(
                """
            {"categories": [
              {"id": " Sea ", "name": " &bSea ", "icon_kind": "CITEM", "icon": " anchor ", "description": "one\ntwo"},
              {"id": "river", "name": "River", "icon_kind": "emoji", "icon": "COD"},
              {"id": "bog", "name": "Bog"},
              {"id": "sea", "name": "Sea again"},
              {"id": "", "name": "No id"}, {"id": "noname", "name": "  "}, "text", null
            ]}
                """,
            ),
        )

        assertThat(s.categories).containsExactly(
            FishingCategory("sea", "&bSea", "citem", "anchor", "one\ntwo"),
            FishingCategory("river", "River", "material", "COD", ""),
            FishingCategory("bog", "Bog", "material", "", ""),
        )
    }

    @Test
    fun settingsWithoutCategoriesHaveNone() {
        assertThat(FishingSettings.parse(JsonObject()).categories).isEmpty()
        assertThat(FishingSettings.parse(obj("""{"categories": null}""")).categories).isEmpty()
        assertThat(FishingSettings.parse(obj("""{"categories": "river"}""")).categories).isEmpty()
    }

    @Test
    fun mapsCategoryParentIdsAndDropsBrokenOrCyclicParents() {
        val s = FishingSettings.parse(
            obj(
                """
            {"categories": [
              {"id": "event", "name": "Event"},
              {"id": "pirate", "name": "Pirate", "parent_id": " EVENT "},
              {"id": "shore", "name": "Shore", "parent_id": "pirate"},
              {"id": "orphan", "name": "Orphan", "parent_id": "missing"},
              {"id": "loop_a", "name": "Loop A", "parent_id": "loop_b"},
              {"id": "loop_b", "name": "Loop B", "parent_id": "loop_a"}
            ]}
                """,
            ),
        )

        assertThat(s.categories.associate { it.id to it.parentId }).containsExactlyEntriesOf(
            mapOf(
                "event" to "",
                "pirate" to "event",
                "shore" to "pirate",
                "orphan" to "",
                "loop_a" to "",
                "loop_b" to "",
            ),
        )
    }

    @Test
    fun mapsJournalAppearanceDefaultsAndOverrides() {
        val def = FishingSettings.parse(JsonObject()).journal
        assertThat(def).isEqualTo(JournalAppearance())
        assertThat(def.rows).isEqualTo(6)
        assertThat(def.contentSlots).containsExactly(*(9..44).toList().toTypedArray())
        assertThat(def.centerSmallLists).isTrue()
        assertThat(def.showSummary).isTrue()
        assertThat(def.loreDividers).isTrue()
        assertThat(def.showUncaught).isTrue()

        val custom = FishingSettings.parse(
            obj(
                """
            {"journal": {
              "title": "&6Journal",
              "category_title": "&6%path%",
              "rows": 5,
              "content_slots": [10, 11, 12, 99],
              "background": "bg_root",
              "category_background": "bg_cat",
              "filler": {"kind": "material", "id": "CYAN_STAINED_GLASS_PANE"},
              "empty_item": {"kind": "citem", "id": "no_fish"},
              "unknown_item": {"kind": "citem", "id": "fish_shadow"},
              "unknown_label": "&8Undiscovered",
              "buttons": {
                "summary": {"slot": 4, "label": "&eStats"},
                "close": {"slot": -1}
              },
              "center_small_lists": false,
              "show_summary": false,
              "lore_dividers": false,
              "show_uncaught": false
            }}
                """,
            ),
        ).journal

        assertThat(custom.title).isEqualTo("&6Journal")
        assertThat(custom.categoryTitle).isEqualTo("&6%path%")
        assertThat(custom.rows).isEqualTo(5)
        assertThat(custom.contentSlots).containsExactly(10, 11, 12)
        assertThat(custom.background).isEqualTo("bg_root")
        assertThat(custom.categoryBackground).isEqualTo("bg_cat")
        assertThat(custom.filler).isEqualTo(JournalIcon("material", "CYAN_STAINED_GLASS_PANE"))
        assertThat(custom.emptyItem).isEqualTo(JournalIcon("citem", "no_fish"))
        assertThat(custom.unknownItem).isEqualTo(JournalIcon("citem", "fish_shadow"))
        assertThat(custom.unknownLabel).isEqualTo("&8Undiscovered")
        assertThat(custom.button("summary")?.label).isEqualTo("&eStats")
        assertThat(custom.button("close")?.slot).isEqualTo(-1)
        assertThat(custom.centerSmallLists).isFalse()
        assertThat(custom.showSummary).isFalse()
        assertThat(custom.loreDividers).isFalse()
        assertThat(custom.showUncaught).isFalse()
    }

    @Test
    fun mapsPerFishHintsFromJsonStringOrObject() {
        assertThat(FishingDAO.mapItem(obj("""{"id": "a"}""")).hints).isEqualTo(FishHints())
        val fromString = FishingDAO.mapItem(
            obj("""{"id": "a", "hints": "{\"conditions\":{\"enabled\":true,\"matchtype\":\"one\",\"text\":\"Only in rain\"}}"}"""),
        )
        assertThat(fromString.hints.conditions).isEqualTo(FishHint(enabled = true, matchtype = "one", text = "Only in rain"))
        assertThat(fromString.hints.rarity.enabled).isFalse()

        val fromObject = FishingDAO.mapItem(
            obj("""{"id": "b", "hints": {"custom": {"enabled": true, "text": "Line 1\nLine 2"}}}"""),
        )
        assertThat(fromObject.hints.custom).isEqualTo(FishHint(enabled = true, matchtype = "all", text = "Line 1\nLine 2"))
    }

    private fun obj(json: String): JsonObject = JsonParser.parseString(json).asJsonObject
}
