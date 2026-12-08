package me.hektortm.wossystems.systems.magic

import me.hektortm.wosCore.WoSCore
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.magic.cast.CastService
import me.hektortm.wossystems.systems.magic.cast.FallGuard
import me.hektortm.wossystems.systems.magic.cast.SpellDeaths
import me.hektortm.wossystems.systems.magic.cast.SpellLitter
import me.hektortm.wossystems.systems.magic.cast.SpellLocks
import me.hektortm.wossystems.systems.magic.cast.SpellVisuals
import me.hektortm.wossystems.systems.magic.cast.TimedStates
import me.hektortm.wossystems.systems.magic.ring.RingService
import me.hektortm.wossystems.systems.magic.ring.SpellPicker
import me.hektortm.wossystems.systems.magic.ring.SpellbookMenu
import me.hektortm.wossystems.systems.resourcepack.Glyph
import org.bukkit.Bukkit
import org.bukkit.event.Listener

/**
 * WoS magic (spec 2026-10-19-magic-system-design): spells built in the portal, cast from
 * the HUD ring with a bound wand, paid with mana. This wires its parts together; built in
 * `onEnable` after the DAOs, before players can join.
 */
class MagicSystem(val plugin: WoSSystems, private val hub: DAOHub) {

    val stores: MagicStores = hub.magicStores
    val players = MagicPlayers(plugin, hub.sessions, hub.writer, stores)
    val wands = WandService(plugin, hub, this)
    val wandMenu = WandMenu(this)
    val mana = ManaService(plugin, this)
    val levels = LevelService(plugin, players)
    val cast: CastService
    val ring: RingService
    val spellbook = SpellbookMenu(this)
    val picker = SpellPicker(this)

    init {
        val deaths = SpellDeaths()
        val falls = FallGuard(plugin)
        val litter = SpellLitter(plugin, hub.citemDAO)
        val states = TimedStates(plugin, falls)
        val visuals = SpellVisuals(plugin, litter)
        cast = CastService(plugin, this, deaths, levels, falls, litter, states, visuals, SpellLocks(plugin, hub))
        ring = RingService(plugin, this)
        val listeners: List<Listener> =
            listOf(WandListener(plugin, wands), wandMenu, mana, deaths, ring, spellbook, picker, cast.charges(), falls, litter, states, visuals)
        for (l in listeners) Bukkit.getPluginManager().registerEvents(l, plugin)
        // A wand citem or skin edited in the portal: online wands are redrawn.
        hub.citemDAO.onChange(::refreshWands)
        stores.skinStore.onChange { refreshWands() }
        mana.start()
        ring.start()
        cast.charges().start()
        falls.start()
    }

    private fun refreshWands() {
        Bukkit.getScheduler().runTask(plugin, Runnable { Bukkit.getOnlinePlayers().forEach(wands::refresh) })
    }

    /** Magic is off on the hub unless the settings turn it on (spec §6.4). */
    fun enabledHere(): Boolean = !"hub".equals(WoSCore.identity().id(), ignoreCase = true) || stores.settings.hubEnabled

    fun glyph(id: String): Glyph? = hub.glyphDAO.get(id)
}
