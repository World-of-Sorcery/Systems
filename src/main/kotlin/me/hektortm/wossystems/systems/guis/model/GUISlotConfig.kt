package me.hektortm.wossystems.systems.guis.model

import me.hektortm.wossystems.condition.Condition

class GUISlotConfig(
    val gui_id: String?,
    val page_id: Int,
    val slot_id: Int,
    val config_id: String?,
    val matchtype: String?,
    val amount: Int,
    val isVisible: Boolean,
    val material: String?,
    val display_name: String?,
    val lore: String?,
    val model: String?,
    val color: String?,
    val tooltip: String?,
    val isEnchanted: Boolean,
    val global_actions: List<String>?,
    val right_actions: List<String>?,
    val left_actions: List<String>?,
    val isConfirm: Boolean,
    val sound: String?,
    val checks: List<GUICheck>,
    val conditions: List<Condition>,
    /** Cost, cooldown, trade, extra click types, post-use … (see [GUIItemBehaviour]). */
    val behaviour: GUIItemBehaviour,
)
