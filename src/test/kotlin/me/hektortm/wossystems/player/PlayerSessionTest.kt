package me.hektortm.wossystems.player

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import me.hektortm.wossystems.util.IdRules
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class PlayerSessionTest {

    @Test
    fun prefixesDecideHowSavedStateIsRead() {
        val s = PlayerSession.fromJson(
            obj(
                """
            {
              "player": {"uuid": "$UUID_STR", "username": "Steve"},
              "stats": [{"stat_id": "weekly_fish", "value": 7}, {"stat_id": "fish", "value": 9}],
              "unlockables": [{"unlockable_id": "temp_pass", "temp": true}, {"unlockable_id": "tempremove_door", "temp": false, "hidden": true},
                {"unlockable_id": "old", "temp": true}],
              "cooldowns": [{"cooldown_id": "present_chest", "started_at": "2020-01-01T10:00:00Z", "online_ms": 60000}],
              "local_cooldowns": [{"cooldown_id": "weekly_lever", "interaction_key": "world,1,2,3", "started_at": "2026-01-01T11:00:00Z"}]
            }
                """,
            ),
        )
        assertThat(s.permanentUnlocks).containsExactly("temp_pass")
        assertThat(s.tempUnlocks).containsExactly("old")
        // It ran for a minute while they were online, however long they were away.
        assertThat(Duration.between(s.cooldowns["present_chest"], Instant.now()).toSeconds()).isBetween(60L, 65L)

        s.clear(setOf(IdRules.Period.WEEKLY))
        assertThat(s.stats).containsOnlyKeys("fish")
        assertThat(s.localCooldowns).isEmpty()
        assertThat(s.cooldowns).containsOnlyKeys("present_chest")
    }

    @Test
    fun parsesTheFullSessionDocument() {
        val s = PlayerSession.fromJson(
            obj(
                """
            {
              "player": {"uuid": "$UUID_STR", "username": "Steve"},
              "balances": [{"currency": "gold", "amount": 120}],
              "stats": [{"stat_id": "kills", "value": 7}],
              "unlockables": [{"unlockable_id": "door", "temp": false}, {"unlockable_id": "daily_x", "temp": true}],
              "cosmetics": [
                {"cosmetic_type": "badge", "cosmetic_id": "mage", "obtained_at": "Mon, Jan 01 2024", "equipped": true},
                {"cosmetic_type": "title", "cosmetic_id": "hero", "obtained_at": "Tue, Jan 02 2024", "equipped": false}
              ],
              "nickname": "Stevie",
              "cooldowns": [{"cooldown_id": "chest", "started_at": "2026-01-01T10:00:00Z"}],
              "local_cooldowns": [{"cooldown_id": "lever", "interaction_key": "world,1,2,3", "started_at": "2026-01-01T11:00:00Z"}],
              "timers": [{"timer_id": "parkour1", "started_at": "2026-01-01T12:00:00Z"}],
              "timer_bests": [{"timer_id": "parkour1", "best_ms": 83459}],
              "profile": {"background": "bg", "background_id": "e", "picture": null, "picture_id": null, "bio": "Hi!"},
              "showcase": [{"slot": 0, "citem_id": "sword"}, {"slot": 2, "citem_id": "tome"}],
              "quests": [{"quest_id": "intro", "status": "active", "active_nodes": ["n1"]}],
              "completed_quests": ["tutorial"]
            }
                """,
            ),
        )

        assertThat(s.uuid()).isEqualTo(UUID.fromString(UUID_STR))
        assertThat(s.username()).isEqualTo("Steve")
        assertThat(s.balances).containsEntry("gold", 120L)
        assertThat(s.stats).containsEntry("kills", 7L)
        assertThat(s.permanentUnlocks).containsExactly("door")
        assertThat(s.tempUnlocks).containsExactly("daily_x")
        assertThat(s.cosmetics).containsKeys(
            PlayerSession.cosmeticKey(CosmeticType.BADGE, "mage"),
            PlayerSession.cosmeticKey(CosmeticType.TITLE, "hero"),
        )
        assertThat(s.equippedCosmetics).containsExactly(java.util.Map.entry(CosmeticType.BADGE, "mage"))
        assertThat(s.nickname()).isEqualTo("Stevie")
        assertThat(s.timers).containsEntry("parkour1", Instant.parse("2026-01-01T12:00:00Z"))
        assertThat(s.timerBests).containsEntry("parkour1", 83459L)
        assertThat(s.cooldowns).containsEntry("chest", Instant.parse("2026-01-01T10:00:00Z"))
        assertThat(s.localCooldowns).containsEntry(
            PlayerSession.localCooldownKey("lever", "world,1,2,3"),
            Instant.parse("2026-01-01T11:00:00Z"),
        )
        assertThat(s.bio()).isEqualTo("Hi!")
        assertThat(s.showcase).containsExactlyInAnyOrderEntriesOf(mapOf(0 to "sword", 2 to "tome"))
        assertThat(s.quests).containsKey("intro")
        assertThat(s.completedQuests).containsExactly("tutorial")
    }

    @Test
    fun parsesTheFishingJournal() {
        val s = PlayerSession.fromJson(
            obj(
                """
            {"player": {"uuid": "$UUID_STR", "username": "Steve"},
             "fishing": [{"fish_id": "pike", "caught": 4, "best_size": 31.5}, {"fish_id": "carp", "caught": 1, "best_size": null},
                         {"caught": 2}]}
                """,
            ),
        )

        assertThat(s.fishing).containsOnlyKeys("pike", "carp")
        assertThat(s.fishing["pike"]).isEqualTo(me.hektortm.wossystems.systems.fishing.model.JournalEntry(4, 31.5))
        assertThat(s.fishing["carp"]).isEqualTo(me.hektortm.wossystems.systems.fishing.model.JournalEntry(1, null))
    }

    @Test
    fun readsTheOpenPunishments() {
        fun entry(id: Int, kind: String) =
            """{"id": $id, "player_uuid": "$UUID_STR", "player_name": "Steve", "kind": "$kind", "reason": "x", "actor_name": "Console", "created_at": "2026-12-22T12:00:00Z", "expires_at": null}"""
        val s = PlayerSession.fromJson(
            obj(
                """{"player": {"uuid": "$UUID_STR", "username": "Steve"}, "moderation":
                    {"ban": ${entry(1, "ban")}, "mute": ${entry(2, "mute")}, "warnings": [${entry(3, "warning")}, ${entry(4, "filter")}, ${entry(5, "warning")}]}}""",
            ),
        )
        assertThat(s.ban?.id).isEqualTo(1)
        assertThat(s.mute?.id).isEqualTo(2)
        assertThat(s.warnings.map { it.id }).containsExactly(3L, 5L)
    }

    @Test
    fun aNewPlayerHasEmptyState() {
        val s = PlayerSession.fromJson(obj("""{"player": {"uuid": "$UUID_STR", "username": "New"}, "profile": null, "nickname": null}"""))

        assertThat(s.balances).isEmpty()
        assertThat(s.cosmetics).isEmpty()
        assertThat(s.nickname()).isNull()
        assertThat(s.bio()).isNull()
        assertThat(s.showcase).isEmpty()
    }

    @Test
    fun skipsCosmeticTypesThisVersionDoesNotKnow() {
        val s = PlayerSession.fromJson(
            obj(
                """
            {"player": {"uuid": "$UUID_STR", "username": "X"},
             "cosmetics": [{"cosmetic_type": "aura", "cosmetic_id": "fire", "equipped": true},
                           {"cosmetic_type": "prefix", "cosmetic_id": "mage", "equipped": true}]}
                """,
            ),
        )

        assertThat(s.cosmetics).isEmpty()
        assertThat(s.equippedCosmetics).isEmpty()
    }

    /** A session document with only the player in it gives an empty session (every optional key absent). */
    @Test
    fun aDocumentWithOnlyThePlayerGivesAnEmptySession() {
        val s = PlayerSession.fromJson(obj("""{"player":{"uuid":"$UUID_STR","username":"Steve"}}"""))
        assertThat(s.uuid()).isEqualTo(UUID.fromString(UUID_STR))
        assertThat(s.username()).isEqualTo("Steve")
        assertThat(s.balances).isEmpty()
        assertThat(s.stats).isEmpty()
        assertThat(s.permanentUnlocks).isEmpty()
        assertThat(s.tempUnlocks).isEmpty()
        assertThat(s.cosmetics).isEmpty()
        assertThat(s.equippedCosmetics).isEmpty()
        assertThat(s.cooldowns).isEmpty()
        assertThat(s.localCooldowns).isEmpty()
        assertThat(s.timers).isEmpty()
        assertThat(s.timerBests).isEmpty()
        assertThat(s.quests).isEmpty()
        assertThat(s.completedQuests).isEmpty()
        assertThat(s.showcase).isEmpty()
        assertThat(s.spells).isEmpty()
        assertThat(s.ban).isNull() // an API from before moderation sends none
        assertThat(s.mute).isNull()
        assertThat(s.warnings).isEmpty()
        assertThat(s.nickname()).isNull()
        assertThat(s.bio()).isNull()
        assertThat(s.magic).isNull()
        assertThat(s.spellProgress).isNull()
    }

    private companion object {
        const val UUID_STR = "0f8fad5b-d9cb-469f-a165-70867728950e"

        fun obj(json: String): JsonObject = JsonParser.parseString(json).asJsonObject
    }
}
