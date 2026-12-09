package me.hektortm.wossystems.systems.interactions.model

/**
 * Where an interaction runs: `block:<world>:<x>:<y>:<z>` or `npc:<id>` (scopes local cooldowns).
 * [interactionId] is set while the rows of one interaction are checked: conditions that name
 * one of its rows (`is_looking_at` a display) need it, as row ids are unique per interaction only.
 */
class InteractionKey(val key: String, val interactionId: String? = null) {
    fun forInteraction(id: String?): InteractionKey = InteractionKey(key, id)
}
