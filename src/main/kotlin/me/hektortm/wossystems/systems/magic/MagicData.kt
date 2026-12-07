package me.hektortm.wossystems.systems.magic

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.magic.model.MagicSettings
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * One online player's magic (spec §4, §5.3, §6.1): mana, the base max / regen, the wand
 * record, the ring loadout (16 slots: page 1 then page 2) and the known spells, as stored
 * in wos-api; plus what lives only while online (selection, cooldowns, item attributes).
 */
class MagicData private constructor(mana: Double, baseMax: Double, val baseRegen: Double, wand: Wand?) {

    /** The wand record; the item is drawn from it. */
    data class Wand(val color: String, val skin: String)

    /** A known spell's level and the XP gathered towards the next one (spec §3.5). */
    data class Progress(val level: Int, val xp: Double) {
        companion object {
            val START = Progress(1, 0.0)
        }
    }

    /** A timed bonus of an Attribute effect, until [until] (epoch ms). */
    private data class Bonus(val a: MagicAttributes, val until: Long)

    private val loadout = Array(MagicRules.SLOTS * MagicRules.PAGES) { "" }
    private val known: MutableSet<String> = Collections.synchronizedSet(LinkedHashSet())
    private val progress = ConcurrentHashMap<String, Progress>()

    @Volatile
    private var dirty = false

    // Only while online.
    private var selPage = -1
    private var selPos = -1
    private val cooldownEnds = ConcurrentHashMap<String, Long>()
    private var items = MagicAttributes.NONE

    /** Timed bonuses of Attribute effects (2026-11-03 spec §3) by key: the same key replaces, each goes when its time ends. */
    private val spellBonuses = LinkedHashMap<String, Bonus>()

    // ── mana ──

    /** The mana; set to a value cut to 0 .. [max]. */
    var mana: Double = mana
        @Synchronized get

        @Synchronized set(value) {
            val m = MagicRules.clampMana(value, max)
            if (m != field) {
                field = m
                dirty = true
            }
        }

    /** The max without bonuses; set to a value of at least 0, which cuts the mana to the new [max]. */
    var baseMax: Double = baseMax
        @Synchronized get

        @Synchronized set(value) {
            field = maxOf(0.0, value)
            mana = MagicRules.clampMana(mana, max)
            dirty = true
        }

    /** The effective max (base + item and spell bonuses). */
    val max: Double
        @Synchronized get() = MagicRules.effectiveMax(baseMax, attributes)

    val regen: Double
        @Synchronized get() = MagicRules.effectiveRegen(baseRegen, attributes)

    /** The item bonuses plus the spell bonuses that still run. */
    val attributes: MagicAttributes
        get() = attributes(System.currentTimeMillis())

    /** As [attributes], at [now] (epoch ms). */
    @Synchronized
    fun attributes(now: Long): MagicAttributes {
        spellBonuses.values.removeIf { it.until <= now }
        return spellBonuses.values.fold(items) { a, b -> a + b.a }
    }

    /** A spell's timed bonus until [until] (epoch ms); one with the same key is replaced. */
    @Synchronized
    fun spellBonus(key: String, bonus: MagicAttributes, until: Long) {
        spellBonuses[key] = Bonus(bonus, until)
    }

    /** New item bonuses; mana above the new max is cut. */
    @Synchronized
    fun setItemAttributes(a: MagicAttributes) {
        items = a
        mana = MagicRules.clampMana(mana, max)
    }

    /** One regen step of [seconds]; true when the mana changed. */
    @Synchronized
    fun regenerate(seconds: Double): Boolean {
        val m = MagicRules.regenStep(mana, max, regen, seconds)
        if (m == mana) return false
        mana = m
        return true
    }

    // ── wand ──

    var wand: Wand? = wand
        @Synchronized get

        @Synchronized set(value) {
            field = value
            dirty = true
        }

    // ── spells, loadout, selection ──

    /** Known spells in learn order (a copy). */
    fun spells(): List<String> = synchronized(known) { known.toList() }

    fun knows(id: String): Boolean = id in known

    /** Learns a spell and puts it in the first free ring slot; false when already known. */
    @Synchronized
    fun learn(id: String): Boolean {
        if (!known.add(id)) return false
        progress[id] = Progress.START
        if (id !in loadout) {
            val free = MagicRules.firstFreeSlot(loadout)
            if (free >= 0) loadout[free] = id
        }
        dirty = true
        return true
    }

    /** Forgets a spell and clears its ring slots and the selection on it; false when not known. */
    @Synchronized
    fun forget(id: String): Boolean {
        if (!known.remove(id)) return false
        progress.remove(id) // forgetting resets the level (spec §3.5)
        val sel = selected
        for (i in loadout.indices) {
            if (id == loadout[i]) loadout[i] = ""
        }
        if (id == sel) select(-1, -1)
        dirty = true
        return true
    }

    /** The ring loadout (a copy). */
    @Synchronized
    fun loadout(): Array<String> = loadout.clone()

    /** Puts a known spell (or "" to clear) in loadout slot [index] (0..15). */
    @Synchronized
    fun setSlot(index: Int, spellId: String) {
        if (index < 0 || index >= loadout.size) return
        loadout[index] = spellId
        dirty = true
    }

    /** The spell in a ring slot that the player still knows, or null. */
    @Synchronized
    fun slot(page: Int, pos: Int): String? {
        if (page < 0 || pos < 0 || page >= MagicRules.PAGES || pos >= MagicRules.SLOTS) return null
        val id = loadout[page * MagicRules.SLOTS + pos]
        return if (id.isEmpty() || id !in known) null else id
    }

    @Synchronized
    fun select(page: Int, pos: Int) {
        selPage = page
        selPos = pos
    }

    val selectedPage: Int
        @Synchronized get() = selPage

    val selectedPos: Int
        @Synchronized get() = selPos

    /** The selected spell, or null (nothing selected, or the slot no longer holds a known spell). */
    val selected: String?
        @Synchronized get() = slot(selPage, selPos)

    // ── levels ──

    /** A spell's progress (level 1, no XP for a spell not known). */
    fun progress(spellId: String): Progress = progress[spellId] ?: Progress.START

    /** The saved level of a spell (1 when not known). */
    fun level(spellId: String): Int = progress(spellId).level

    /** New progress of a known spell; nothing for one not known. */
    fun setProgress(spellId: String, p: Progress) {
        if (!knows(spellId)) return
        progress[spellId] = p
        dirty = true
    }

    // ── cooldowns (per spell, only while online) ──

    fun startCooldown(spellId: String, until: Long) {
        cooldownEnds[spellId] = until
    }

    /** Milliseconds left on the spell's cooldown (0: ready). */
    fun cooldownLeft(spellId: String, now: Long): Long = cooldownEnds[spellId]?.let { maxOf(0L, it - now) } ?: 0L

    // ── saving ──

    val isDirty: Boolean
        get() = dirty

    fun markDirty() {
        dirty = true
    }

    /** Clears the dirty flag; true when there was something to save. */
    fun takeDirty(): Boolean {
        val was = dirty
        dirty = false
        return was
    }

    /** The body of `PUT /v1/players/{uuid}/magic`. */
    @Synchronized
    fun body(): Map<String, Any?> = linkedMapOf(
        "mana" to mana,
        "max_mana" to baseMax,
        "mana_regen" to baseRegen,
        "wand" to wand?.let { linkedMapOf("color" to it.color, "skin" to it.skin) },
        "loadout" to loadout.toList(),
        "spell_progress" to progress.mapValuesTo(LinkedHashMap()) { (_, p) -> mapOf("level" to p.level, "xp" to p.xp) },
    )

    companion object {
        /**
         * From the session's `magic` (null for a player without magic data yet), `spells` and
         * `spell_progress` ({id: {level, xp}}; a known spell without one starts at level 1).
         */
        fun fromSession(magic: JsonObject?, spells: List<String>, spellProgress: JsonObject?, start: MagicSettings): MagicData {
            val d = if (magic == null) {
                MagicData(MagicRules.clampMana(start.startMana, start.startMaxMana), start.startMaxMana, start.startManaRegen, null)
            } else {
                val w = Json.field(magic, "wand")?.takeIf { it.isJsonObject }?.asJsonObject
                MagicData(num(magic, "mana"), num(magic, "max_mana"), num(magic, "mana_regen"),
                    w?.let { Wand(Json.str(it, "color", "#FFFFFF"), Json.str(it, "skin", "")) })
                    .also { m -> Json.strings(magic, "loadout").take(m.loadout.size).forEachIndexed { i, id -> m.loadout[i] = id } }
            }
            d.known.addAll(spells)
            for (id in spells) {
                val p = spellProgress?.get(id)?.takeIf { it.isJsonObject }?.asJsonObject
                d.progress[id] = if (p == null) Progress.START else Progress(maxOf(1, Json.integer(p, "level", 1)), maxOf(0.0, num(p, "xp")))
            }
            return d
        }

        private fun num(o: JsonObject, key: String): Double {
            val e = Json.field(o, key)
            return if (e != null && e.isJsonPrimitive && e.asJsonPrimitive.isNumber) e.asDouble else 0.0
        }
    }
}
