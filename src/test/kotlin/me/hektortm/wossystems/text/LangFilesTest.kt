package me.hektortm.wossystems.text

import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class LangFilesTest {

    /**
     * YAML reads a bare `yes:` / `no:` / `on:` / `off:` key as true / false, so `delete.yes`
     * is stored as `delete.true` and the game shows "Message not found" (bug #43).
     */
    @Test
    fun noKeyIsReadAsABoolean() {
        val files = File("src/main/resources/lang").listFiles { f -> f.name.endsWith(".yml") }!!
        assertTrue(files.isNotEmpty())
        val bad = files.flatMap { file ->
            YamlConfiguration.loadConfiguration(file).getKeys(true)
                .filter { key -> key.split('.').any { it == "true" || it == "false" } }
                .map { "${file.name}: $it" }
        }
        assertTrue(bad.isEmpty(), "keys YAML reads as booleans (rename them): $bad")
    }
}
