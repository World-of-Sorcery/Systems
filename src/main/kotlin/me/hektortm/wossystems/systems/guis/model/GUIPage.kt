package me.hektortm.wossystems.systems.guis.model

import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

@Table("gui_pages")
class GUIPage(
    @field:Column(name = "gui_id", type = "TEXT") val guiId: String?,
    @field:Column(name = "page_id", type = "INT") val pageId: Int,
    val slots: List<GUISlot>,
)
