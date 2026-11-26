package me.hektortm.wossystems.systems.guis.model

import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

@Table("gui_slots")
class GUISlot(
    @field:Column(name = "gui_id", primaryKey = true) val guiId: String?,
    @field:Column(name = "page_id", primaryKey = true) val page_id: Int,
    @field:Column(name = "slot_id", primaryKey = true) val slot_id: Int,
    @field:Column(name = "active") val isActive: Boolean,
    val configs: List<GUISlotConfig>,
)
