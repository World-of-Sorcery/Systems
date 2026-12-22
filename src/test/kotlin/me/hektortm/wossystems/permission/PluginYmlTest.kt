package me.hektortm.wossystems.permission

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.permissions.PermissionDefault
import org.bukkit.plugin.PluginDescriptionFile
import org.junit.jupiter.api.Test
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * plugin.yml declares exactly the nodes Systems checks, each with a
 * description: that list is what the portal shows (WoSCore sends it).
 */
class PluginYmlTest {

    private fun pluginYml(): PluginDescriptionFile =
        javaClass.classLoader.getResourceAsStream("plugin.yml")!!.use { input ->
            PluginDescriptionFile(InputStreamReader(input, StandardCharsets.UTF_8))
        }

    @Test
    fun permissionsSectionMatchesTheEnum() {
        val d = pluginYml()
        val declared = d.permissions.map { it.name }.toSet()
        val checked = Permissions.entries.map { it.permission }.toSet()
        assertThat(declared).isEqualTo(checked)
        assertThat(d.permissions).allSatisfy { p -> assertThat(p.description).isNotBlank() }
    }

    @Test
    fun everyPlayerCanReportAndNobodyIsExemptByDefault() {
        val defaults = pluginYml().permissions.associate { it.name to it.default }
        assertThat(defaults["report.use"]).isEqualTo(PermissionDefault.TRUE)
        assertThat(defaults["moderation.exempt"]).isEqualTo(PermissionDefault.FALSE)
    }

    @Test
    fun msgReplacesVanillaWhispers() {
        val d = pluginYml()
        assertThat(d.commands["msg"]).containsEntry("permission", "chat.msg")
        assertThat(d.commands["msg"]!!["aliases"] as List<*>).containsExactlyInAnyOrder("tell", "w", "whisper")
        assertThat(d.commands["r"]).containsEntry("permission", "chat.msg")
        assertThat(d.commands["r"]!!["aliases"] as List<*>).containsExactly("reply")
        // Everyone could whisper with vanilla /msg: the replacement must not take that away.
        assertThat(d.permissions.single { it.name == "chat.msg" }.default).isEqualTo(PermissionDefault.TRUE)
    }
}
