package me.hektortm.wossystems.systems.guis.model

import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table
import org.bukkit.inventory.ItemStack

@Table("gui_slot_configs")
class GUISlotConfig(
    @field:Column(name = "gui_id", primaryKey = true) val gui_id: String?,
    @field:Column(name = "page_id", primaryKey = true) val page_id: Int,
    @field:Column(name = "slot_id", primaryKey = true) val slot_id: Int,
    @field:Column(name = "config_id", primaryKey = true) val config_id: String?,
    @field:Column(name = "matchtype", type = "TEXT") val matchtype: String?,
    @field:Column(name = "amount", type = "INT") val amount: Int,
    @field:Column(name = "visible", type = "BOOLEAN") val isVisible: Boolean,
    @field:Column(name = "material", type = "TEXT") val material: String?,
    @field:Column(name = "display_name", type = "TEXT") val display_name: String?,
    @field:Column(name = "lore", type = "TEXT") val lore: String?,
    @field:Column(name = "model", type = "TEXT") val model: String?,
    @field:Column(name = "color", type = "TEXT") val color: String?,
    @field:Column(name = "tooltip", type = "TEXT") val tooltip: String?,
    @field:Column(name = "enchanted") val isEnchanted: Boolean,
    /** Built at runtime from the raw DB fields above — not a DB column itself. */
    val guiItem: ItemStack?,
    @field:Column(name = "global_actions", type = "TEXT") val global_actions: List<String>?,
    @field:Column(name = "right_actions", type = "TEXT") val right_actions: List<String>?,
    @field:Column(name = "left_actions", type = "TEXT") val left_actions: List<String>?,
    @field:Column(name = "confirm") val isConfirm: Boolean,
    @field:Column(name = "sound", type = "TEXT") val sound: String?,
    @field:Column(name = "checks", type = "JSON") val checks: List<GUICheck>,
    val conditions: List<Condition>,
    /** Cost, cooldown, trade, extra click types, post-use … (see [GUIItemBehaviour]). */
    val behaviour: GUIItemBehaviour,
)
