package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.MagicAttributes
import org.bukkit.potion.PotionEffectTypeCategory
import java.util.Locale

/** The pure decisions of the combat effects (more-nodes spec §4.5, Attribute: 2026-11-03 spec §3). */
object EffectRules {

    private val NOT_KEY_CHAR = Regex("[^a-z0-9._-]")

    /** What lifesteal heals: `pct` percent of the health (and absorption) really lost, `before` → `after`. */
    @JvmStatic
    fun lifesteal(pct: Double, before: Double, after: Double): Double = maxOf(0.0, before - after) * pct / 100

    /**
     * An Attribute effect's bonus on a magic attribute (`max_mana`, `mana_regen`,
     * `cooldown`, `spell_damage`: always added, in their own units); null for a
     * Minecraft attribute.
     */
    @JvmStatic
    fun magicBonus(attribute: String, amount: Double): MagicAttributes? = when (attribute) {
        "max_mana" -> MagicAttributes(amount, 0.0, 0.0, 0.0)
        "mana_regen" -> MagicAttributes(0.0, amount, 0.0, 0.0)
        "cooldown" -> MagicAttributes(0.0, 0.0, amount, 0.0)
        "spell_damage" -> MagicAttributes(0.0, 0.0, 0.0, amount)
        else -> null
    }

    /**
     * The key of a spell's change of one attribute: the same spell and attribute share it, so
     * a new change replaces the old one; other spells' changes add up.
     */
    @JvmStatic
    fun attributeKey(spellId: String, attribute: String): String =
        "spell_attr_" + spellId.lowercase(Locale.ROOT).replace(NOT_KEY_CHAR, "_") + "_" + attribute

    /** The modifier amount: `add` as written; `percent` as a share (multiplies the value by 1 + amount / 100). */
    @JvmStatic
    fun modifierAmount(mode: String, amount: Double): Double = if ("percent" == mode) amount / 100 else amount

    /** Mana a take or drain removes: at most what the target has. */
    @JvmStatic
    fun manaTaken(has: Double, amount: Double): Double = maxOf(0.0, minOf(has, amount))

    /**
     * Whether cleanse / dispel removes an effect of `category`: harmful / helpful by
     * category, all of them, or (one) only the named effect.
     */
    @JvmStatic
    fun removes(mode: String, category: PotionEffectTypeCategory, isNamed: Boolean): Boolean = when (mode) {
        "harmful" -> category == PotionEffectTypeCategory.HARMFUL
        "helpful" -> category == PotionEffectTypeCategory.BENEFICIAL
        "all" -> true
        else -> isNamed
    }
}
