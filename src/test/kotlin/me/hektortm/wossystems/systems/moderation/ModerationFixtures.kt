package me.hektortm.wossystems.systems.moderation

import me.hektortm.wosCore.LangManager
import org.bukkit.configuration.file.YamlConfiguration
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID

/** Entries and the real texts of lang/moderation.yml for the moderation tests. */
object ModerationFixtures {
    val STEVE: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555")
    val MOD: UUID = UUID.fromString("99999999-0000-0000-0000-000000000001")
    val NOW: Instant = Instant.parse("2026-12-22T12:00:00Z")

    fun entry(
        kind: EntryKind, id: Long = 128, reason: String = "Griefing", actor: UUID? = MOD,
        expiresAt: Instant? = null, revokedBy: UUID? = null, revoked: Boolean = revokedBy != null, replacedBy: Long? = null,
    ) = ModerationEntry(
        id, STEVE, "Steve", kind, reason, actor, if (actor == null) "Console" else "Mod", NOW, expiresAt, null,
        if (revoked) NOW else null, revokedBy, if (revoked) "Admin" else null, replacedBy,
    )

    /** A LangManager that answers with the texts of the jar, a missing one as a failure. */
    fun lang(): LangManager {
        val yaml = ModerationFixtures::class.java.classLoader.getResourceAsStream("lang/moderation.yml")!!.use {
            YamlConfiguration.loadConfiguration(InputStreamReader(it, StandardCharsets.UTF_8))
        }
        val lang = mock(LangManager::class.java)
        `when`(lang.getMessage(anyString(), anyString())).thenAnswer { call ->
            check(call.getArgument<String>(0) == "moderation")
            checkNotNull(yaml.getString(call.getArgument(1))) { "no text ${call.getArgument<String>(1)}" }
        }
        return lang
    }
}
