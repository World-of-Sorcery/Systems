package me.hektortm.wossystems.systems.guis.model


class GUISlot(
    val guiId: String?,
    val page_id: Int,
    val slot_id: Int,
    val isActive: Boolean,
    val configs: List<GUISlotConfig>,
)
