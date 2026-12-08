package me.hektortm.wossystems.systems.loottables.model

/**
 * One weighted entry of a loot table.
 *
 * @param value     the id (or command line) of what is given
 * @param parameter the amount for a custom item
 */
class LoottableItem(val weight: Int, val type: LoottableItemType, val value: String?, val parameter: Int)
