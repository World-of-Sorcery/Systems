package me.hektortm.wossystems.systems.magic

import me.hektortm.wossystems.systems.magic.model.MagicSettings
import java.awt.Color
import java.util.Locale
import java.util.Random
import kotlin.math.ceil
import kotlin.math.floor

/** The server-free rules of magic (mana, attributes, cooldowns, wand colour, ring keys). */
object MagicRules {

    /** Ring slots per page. */
    const val SLOTS = 8

    /** Ring pages. */
    const val PAGES = 2

    /** Cooldown reduction never goes beyond this (%). */
    const val MAX_COOLDOWN_REDUCTION = 80.0

    fun effectiveMax(baseMax: Double, a: MagicAttributes): Double = maxOf(0.0, baseMax + a.maxMana)

    fun effectiveRegen(baseRegen: Double, a: MagicAttributes): Double = maxOf(0.0, baseRegen + a.regen)

    fun clampMana(mana: Double, max: Double): Double = maxOf(0.0, minOf(mana, max))

    fun regenStep(mana: Double, max: Double, regen: Double, seconds: Double): Double = clampMana(mana + regen * seconds, max)

    /** A cooldown of [seconds], shortened by the cooldown attribute (capped at 80 %). */
    fun cooldownMillis(seconds: Double, reductionPct: Double): Long {
        val r = maxOf(0.0, minOf(reductionPct, MAX_COOLDOWN_REDUCTION))
        return Math.round(seconds * 1000 * (1 - r / 100))
    }

    /** Damage raised (or lowered) by the spell damage attribute; never negative. */
    fun damage(amount: Double, damagePct: Double): Double = maxOf(0.0, amount * (1 + damagePct / 100))

    /** A random colour inside the settings' HSB range, as `#RRGGBB`. */
    fun wandColor(r: MagicSettings.ColorRange, random: Random): String {
        val h = (between(r.hueMin, r.hueMax, random) / 360.0).toFloat()
        val s = (between(r.satMin, r.satMax, random) / 100.0).toFloat()
        val b = (between(r.briMin, r.briMax, random) / 100.0).toFloat()
        return String.format("#%06X", Color.HSBtoRGB(h, s, b) and 0xFFFFFF)
    }

    private fun between(lo: Double, hi: Double, random: Random): Double = if (hi <= lo) lo else lo + random.nextDouble() * (hi - lo)

    /** The first empty loadout slot (page 1 first), or -1 when all are taken. */
    fun firstFreeSlot(loadout: Array<String>): Int = loadout.indexOfFirst { it.isEmpty() }

    /** The number key (1..9) of ring position [pos] (0 = top, clockwise) with the wand in hotbar slot [wand] (0..8). */
    fun keyOf(pos: Int, wand: Int): Int = (wand + 1 + pos) % 9 + 1

    /** The ring position a hotbar slot (0..8) stands for, or -1 for the wand's own slot. */
    fun posOf(slot: Int, wand: Int): Int {
        val p = Math.floorMod(slot - wand - 1, 9)
        return if (p == SLOTS) -1 else p
    }

    /** Mana as players see it: whole points. */
    fun manaText(mana: Double): String = floor(mana).toLong().toString()

    /** Seconds left: one decimal below 10 s, whole seconds above. */
    fun seconds(millis: Long): String {
        val s = millis / 1000.0
        return if (s < 10) String.format(Locale.ROOT, "%.1f", s) else ceil(s - 0.5).toLong().toString()
    }
}
