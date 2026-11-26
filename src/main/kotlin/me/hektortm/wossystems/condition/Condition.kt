package me.hektortm.wossystems.condition

/**
 * Immutable triple representing a single named condition used by the condition
 * evaluation system.
 *
 * A condition is evaluated at runtime by [ConditionHandler.evaluate] against a
 * player's current state. The three fields correspond to the condition
 * type ([name]), the primary subject ([value]), and an optional
 * secondary constraint ([parameter]).
 *
 * Example: `name="has_stats_greater_than"`, `value="kills"`,
 * `parameter="10"` — evaluates to `true` if the player's `kills` stat exceeds 10.
 *
 * @param name      the condition type name (e.g. `"has_citem"`)
 * @param value     the primary subject (e.g. an item ID, stat name, or region name)
 * @param parameter an optional secondary constraint (e.g. a minimum amount or world name)
 */
class Condition(val name: String?, val value: String?, val parameter: String?)
