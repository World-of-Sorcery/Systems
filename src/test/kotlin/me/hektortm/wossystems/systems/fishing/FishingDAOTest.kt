package me.hektortm.wossystems.systems.fishing

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.systems.fishing.model.FishingSettings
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

    private fun obj(json: String): JsonObject = JsonParser.parseString(json).asJsonObject
}
