package me.hektortm.wossystems.systems.cscreens.model

import me.hektortm.wossystems.systems.cscreens.CscreenSettings

/**
 * A custom screen as staff built it in the portal: its title, type and
 * settings, and its three ordered lists of elements. Each element has its own
 * conditions (condition type `cscreen`, id `<screen>:<kind>:<element>`).
 *
 * @param type notice, confirmation, buttons, list or links
 */
@JvmRecord
data class Cscreen(
    val id: String?,
    val title: String,
    val type: String,
    val settings: CscreenSettings.Screen,
    val body: List<Element<CscreenSettings.Body>>,
    val inputs: List<Element<CscreenSettings.Input>>,
    val buttons: List<Element<CscreenSettings.Button>>,
) {
    /** One body element, input or button. `matchtype`: all or one of its conditions. */
    @JvmRecord
    data class Element<T>(val id: Int, val matchtype: String, val settings: T)
}
