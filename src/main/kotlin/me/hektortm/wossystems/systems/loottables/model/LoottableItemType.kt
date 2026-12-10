package me.hektortm.wossystems.systems.loottables.model

/**
 * What a loot table item gives: a command line, an interaction, a dialog, a GUI, a custom item,
 * a chat message (clickable parts as in `send_message`) or a custom item dropped on the ground
 * that only the player can pick up.
 */
enum class LoottableItemType {
    COMMAND,
    INTERACTION,
    DIALOG,
    GUI,
    CITEM,
    MESSAGE,
    DROP,
}
