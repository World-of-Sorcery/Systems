package me.hektortm.wossystems.systems.commands

import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.commands.model.BasicCommand
import java.util.logging.Logger

/** Custom chat commands bound to an interaction (`/v1/content/commands`). */
class CommandsDAO(registry: ContentRegistry, api: WosApi, log: Logger) {
    private val store: ContentStore<BasicCommand> = registry.register(
        ContentStore(
            "commands", "Command",
            ApiSource.flat(
                api, "/v1/content/commands", "command",
                { j -> BasicCommand(Json.str(j, "command"), Json.str(j, "interaction"), Json.str(j, "permission")) },
                log,
            ),
        ),
    )

    /** Every custom command definition. */
    fun getCommands(): List<BasicCommand> = ArrayList(store.all())
}
