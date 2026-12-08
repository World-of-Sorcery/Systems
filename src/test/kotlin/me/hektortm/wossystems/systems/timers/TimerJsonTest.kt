package me.hektortm.wossystems.systems.timers

import com.google.gson.JsonParser
import me.hektortm.wossystems.systems.timers.model.Timer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class TimerJsonTest {

    @Test
    fun readsTheCommandLists() {
        val t = Timer.fromJson(
            JsonParser.parseString(
                """
                {"id": "parkour1", "max_duration": 120, "start_commands": ["send_message &aGo!"],
                 "finish_commands": ["send_message &7Your time: {timers.last:parkour1}"], "new_best_commands": ["cgive @p trophy", "eco give @p gold 5"]}
                """.trimIndent(),
            ).asJsonObject,
        )
        assertThat(t.id).isEqualTo("parkour1")
        assertThat(t.maxDuration).isEqualTo(120)
        assertThat(t.startCommands).containsExactly("send_message &aGo!")
        assertThat(t.finishCommands).containsExactly("send_message &7Your time: {timers.last:parkour1}")
        assertThat(t.newBestCommands).containsExactly("cgive @p trophy", "eco give @p gold 5")
    }

    @Test
    fun missingListsAreEmptyAndTheDurationAnHour() {
        val t = Timer.fromJson(JsonParser.parseString("{\"id\": \"plain\"}").asJsonObject)
        assertThat(t.maxDuration).isEqualTo(3600)
        assertThat(t.startCommands).isEmpty()
        assertThat(t.finishCommands).isEmpty()
        assertThat(t.newBestCommands).isEmpty()
    }
}
