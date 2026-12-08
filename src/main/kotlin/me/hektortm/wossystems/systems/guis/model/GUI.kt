package me.hektortm.wossystems.systems.guis.model

import me.hektortm.wossystems.database.BaseEntity

class GUI(
    guiId: String?,
    val size: Int,
    val title: String?,
    val type: String?,
    /** Loaded via join from gui_slots — not a direct DB column. */
    val pages: List<GUIPage>,
    val openActions: List<String>?,
    val closeActions: List<String>?,
    /** Run when a clicked item is on cooldown and has no cooldown commands of its own. */
    val cooldownActions: List<String>?,
    /** The items' default post-use ("stay", "close", "next", "previous", "page", "gui") and its target. */
    val postUse: String?,
    val postUseTarget: String?,
    /** The sound when a click leads to another page of this GUI; empty for none. */
    val pageSound: String?,
    /** The glyph id of the background this GUI draws by itself (null for none), and the rules that pick another. */
    val background: String?,
    backgroundRules: List<BackgroundRule>?,
) : BaseEntity(guiId) {

    val backgroundRules: List<BackgroundRule> = backgroundRules ?: listOf()

    val guiId: String?
        get() = id

    /** Fluid: visible items fill the slots in order, without gaps. */
    val isFluid: Boolean
        get() = "fluid".equals(type, ignoreCase = true)
}
