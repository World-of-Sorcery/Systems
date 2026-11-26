package me.hektortm.wossystems.systems.guis

import me.hektortm.wossystems.systems.guis.model.GUIPage
import java.util.concurrent.ConcurrentHashMap

/**
 * Which GUI pages show a cooldown placeholder (and so are redrawn every second while open).
 * Worked out once per page and kept until the GUIs or the custom items reload ([clear]):
 * a page's texts are its configs' names and lores and the name and lore of a custom item
 * used as a look, read through `citemTexts` (citem id → its texts as typed).
 */
class CooldownPages(private val citemTexts: (String) -> List<String>) {

    /** By page object (GUIPage has no equals of its own): a reloaded GUI brings new pages. */
    private val shows = ConcurrentHashMap<GUIPage, Boolean>()

    fun shows(page: GUIPage): Boolean = shows.computeIfAbsent(page) { GuiRules.showsCooldown(texts(it)) }

    /** Forgets every answer (after a GUI or custom item reload). */
    fun clear() = shows.clear()

    /** Every text of a page that is drawn with placeholders. */
    private fun texts(page: GUIPage): List<String?> {
        val texts = ArrayList<String?>()
        for (slot in page.slots) {
            for (config in slot.configs) {
                texts.add(config.display_name)
                texts.add(config.lore)
                val citemId = config.behaviour.citemId
                if (citemId != null) texts.addAll(citemTexts(citemId))
            }
        }
        return texts
    }
}
