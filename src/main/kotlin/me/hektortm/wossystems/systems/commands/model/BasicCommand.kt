package me.hektortm.wossystems.systems.commands.model

import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

/**
 * Immutable definition of a command registered at runtime.
 *
 * Maps to the `commands` table. Each record binds a command label to an interaction ID so that
 * when the command is executed the corresponding interaction is triggered via
 * `InteractionManager`. An optional permission node gates access to the command.
 *
 * @param command     the command label (without the leading `/`)
 * @param interaction the interaction ID to trigger when the command is run
 * @param permission  the optional permission node required to use the command;
 *                    may be `null` for public commands
 */
@Table("commands")
class BasicCommand(
    @field:Column(name = "command", primaryKey = true, notNull = true) val command: String?,
    @field:Column(notNull = true) val interaction: String?,
    @field:Column val permission: String?,
)
