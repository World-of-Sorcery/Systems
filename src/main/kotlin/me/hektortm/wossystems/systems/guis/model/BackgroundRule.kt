package me.hektortm.wossystems.systems.guis.model

import me.hektortm.wossystems.condition.Condition

/**
 * A GUI background that applies while its conditions pass. `matchtype`
 * is "all" or "one" (any); rules are tried in order and the first that passes wins.
 */
@JvmRecord
data class BackgroundRule(val id: Int, val background: String, val matchtype: String?, val conditions: List<Condition>)
