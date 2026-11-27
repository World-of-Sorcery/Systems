package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.pvp.PvpCheck
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.systems.magic.LevelService
import me.hektortm.wossystems.systems.magic.MagicData
import me.hektortm.wossystems.systems.magic.MagicRules
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import me.hektortm.wossystems.systems.magic.model.SpellDef
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.Sound
import org.bukkit.entity.Player
import java.util.Locale
import java.util.function.Function

/**
 * Casting (magic spec §3.2, §3.4, §3.5, §4, §5.1): the checks, the costs, then a [SpellRun].
 * - [Mode.PLAYER] — left-click with the wand: the spell must be known; cooldown,
 *   mana and cast conditions apply.
 * - [Mode.CONTENT] — `spell cast <player> <id>` from content: no wand or
 *   knowing needed; cooldown, mana and conditions apply.
 * - [Mode.FREE] — `… free`: no cooldown, mana, conditions or charge.
 * - [Mode.TEST] — `/spell test`: a draft, free, also where casting is forbidden.
 *
 * Everywhere: magic must be on on this server (off on the hub unless the settings say so).
 * The caster's level of the spell picks its tier. A spell with a charge time charges first
 * ([ChargeService]): cooldown, region and conditions are checked at the click; region,
 * conditions and mana again when it fires, and only then is it paid for. A caster charges
 * one spell at a time; clicking again meanwhile does nothing. Casts from the wand and from
 * content give the caster XP in a spell they know.
 */
class CastService(
    private val plugin: WoSSystems,
    private val magic: MagicSystem,
    private val deaths: SpellDeaths,
    private val levels: LevelService,
    private val falls: FallGuard,
    private val litter: SpellLitter,
    private val states: TimedStates,
    private val visuals: SpellVisuals,
    private val locks: SpellLocks,
) {

    enum class Mode { PLAYER, CONTENT, FREE, TEST }

    enum class Result { CAST, CHARGING, BUSY, UNKNOWN, DISABLED, FORBIDDEN_HERE, NO_DATA, NO_WAND, NOT_KNOWN, COOLDOWN, MANA, CONDITIONS }

    private val charges = ChargeService(plugin, magic, this)
    private val clicks = ClickRouter()
    private val barriers = Barriers()

    fun charges(): ChargeService = charges

    fun clicks(): ClickRouter = clicks

    fun cast(p: Player, spellId: String, mode: Mode): Result {
        val d = magic.stores().spell(spellId) ?: return Result.UNKNOWN
        return cast(p, d, mode)
    }

    fun cast(p: Player, spell: SpellDef, mode: Mode): Result = cast(p, spell, mode, 0)

    /**
     * Casts `spell` (any tier of it); `testLevel` is the level a [Mode.TEST]
     * cast uses (0: the player's own). [Result.CHARGING]: it fires later by itself.
     */
    fun cast(p: Player, spell: SpellDef, mode: Mode, testLevel: Int): Result {
        if (!magic.enabledHere()) return Result.DISABLED
        if (mode != Mode.TEST && !MagicFlags.castAllowed(p)) return Result.FORBIDDEN_HERE
        val data = magic.players().data(p) ?: return Result.NO_DATA
        if (mode == Mode.PLAYER) {
            if (!magic.wands().holdsWand(p)) return Result.NO_WAND
            if (!data.knows(spell.id)) return Result.NOT_KNOWN
        }
        if (charges.isCharging(p)) return Result.BUSY
        val d = spell.at(if (mode == Mode.TEST && testLevel > 0) testLevel else data.level(spell.id))
        if (costs(mode)) {
            if (data.cooldownLeft(d.id, System.currentTimeMillis()) > 0) return Result.COOLDOWN
            if (data.mana() < d.manaCost()) return Result.MANA
            if (!conditionsPass(p, d)) return Result.CONDITIONS
        }
        if (mode != Mode.FREE && d.chargeTime() > 0) {
            charges.begin(p, d, mode)
            return Result.CHARGING
        }
        return fire(p, d, mode)
    }

    /** Fires a tier now: region, conditions and mana again (they may have changed while it charged), then pays and runs it. */
    fun fire(p: Player, d: SpellDef, mode: Mode): Result {
        if (!magic.enabledHere()) return Result.DISABLED
        if (mode != Mode.TEST && !MagicFlags.castAllowed(p)) return Result.FORBIDDEN_HERE
        val data = magic.players().data(p) ?: return Result.NO_DATA
        if (costs(mode)) {
            if (data.mana() < d.manaCost()) return Result.MANA
            if (!conditionsPass(p, d)) return Result.CONDITIONS
            val now = System.currentTimeMillis()
            data.setMana(data.mana() - d.manaCost())
            data.startCooldown(d.id, now + MagicRules.cooldownMillis(d.cooldown(), data.attributes().cooldownPct()))
        }
        val eye = p.eyeLocation
        val dir = eye.direction.normalize()
        val tip = eye.clone().add(dir.clone().multiply(0.6))
        val wandColor = wandColor(data)
        SpellFx.sound(p.location, d.castSound(), 1f, 1f)
        if (d.castParticle().isNotBlank()) {
            SpellFx.particle(tip, d.castParticle(), if ("wand" == d.castColor()) wandColor else d.castColor(), 6, 0.08)
        }
        Bukkit.getPluginManager().callEvent(SpellCastEvent(p, d, tip))
        val gainsXp = costs(mode) && data.knows(d.id)
        val base = d.at(1) // XP and levels follow the whole spell, not this tier
        val xp = if (!gainsXp) SpellRun.XpSink.NONE else object : SpellRun.XpSink {
            override fun hit() {
                levels.giveXp(p, base, d.xpHit())
            }

            override fun kill() {
                levels.giveXp(p, base, d.xpKill())
            }
        }
        val spells = Function<String, SpellDef?> { id ->
            val s = magic.stores().spell(id)
            val now = magic.players().data(p)
            s?.at(if (now == null) 1 else now.level(id)) // level 1 when not known
        }
        val services = SpellRun.Services(clicks, litter, barriers, states, visuals, locks, spells, Function { magic.players().data(it) })
        SpellRun(plugin, p, d, wandColor, data.attributes().damagePct(), pvp(), deaths, xp, falls, services)
            .run(d.roots, SpellRun.Ctx.of(tip, dir, null, p, 0.0))
        if (gainsXp) levels.giveXp(p, base, d.xpCast())
        return Result.CAST
    }

    private fun conditionsPass(p: Player, d: SpellDef): Boolean {
        val conds = d.conditions()
        if (conds.isEmpty()) return true
        val handler = plugin.conditionHandler
        if (d.matchOne()) return conds.any { handler.evaluate(p, it, null) }
        return handler.checkConditions(p, conds, null)
    }

    /** Tells the player why a cast didn't happen (nothing for CAST, CHARGING and BUSY). */
    @Suppress("DEPRECATION") // translateAlternateColorCodes: a spell's fail message is legacy-formatted
    fun explain(p: Player, spell: SpellDef, r: Result) {
        var left = 0L
        val data = magic.players().data(p)
        val d = if (data == null) spell else spell.at(data.level(spell.id))
        if (data != null) left = data.cooldownLeft(d.id, System.currentTimeMillis())
        when (r) {
            Result.CAST, Result.CHARGING, Result.BUSY -> {}
            Result.CONDITIONS -> {
                if (d.failMessage().isNotBlank()) p.sendMessage(ChatColor.translateAlternateColorCodes('&', d.failMessage()))
                else Utils.error(p, MagicText.FILE, "cast.conditions", "%spell%", d.name())
            }
            Result.COOLDOWN -> MagicText.actionBar(p, "cast.cooldown", "%spell%", d.name(), "%seconds%", MagicRules.seconds(left))
            Result.MANA -> {
                MagicText.actionBar(p, "cast.mana", "%spell%", d.name(), "%cost%", MagicRules.manaText(d.manaCost()))
                p.playSound(p.location, Sound.BLOCK_FIRE_EXTINGUISH, 0.4f, 1.6f)
            }
            else -> Utils.error(p, MagicText.FILE, "cast." + r.name.lowercase(Locale.ROOT), "%spell%", d.name())
        }
    }

    companion object {
        private fun costs(mode: Mode): Boolean = mode == Mode.PLAYER || mode == Mode.CONTENT

        /**
         * The PvP plugin's rule (magic spec §8: both have PvP on, or the region forces it), which it
         * registers as Core's [PvpCheck]. Without the PvP plugin no player harms another.
         */
        private fun pvp(): PvpCheck = Bukkit.getServicesManager().load(PvpCheck::class.java) ?: PvpCheck { _, _ -> false }

        @JvmStatic
        fun wandColor(data: MagicData): String = data.wand()?.color() ?: "#FFFFFF"
    }
}
