package me.hektortm.wossystems.systems.loottables.model

/** What a loot table item gives: a command line, an interaction, a dialog, a GUI or a custom item. */
enum class LoottableItemType {
    COMMAND,
    INTERACTION,
    DIALOG,
    GUI,
    CITEM,
}
