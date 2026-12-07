package me.hektortm.wossystems.systems.magic.ring

import me.hektortm.wossystems.systems.magic.MagicData
import me.hektortm.wossystems.systems.magic.MagicRules
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import me.hektortm.wossystems.systems.magic.cast.CastService
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.title.Title
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockDamageEvent
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerItemHeldEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.plugin.Plugin
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The spell ring and its inputs while the wand is in the main hand (magic spec §5.1, §5.2):
 * right-click opens / closes it, a number key selects that slot's spell (the ring closes a
 * moment later), F flips the page, left-click casts the selected spell; sneak + right-click
 * opens the spellbook. The selection stays after the ring closes. The ring closes by itself
 * after 6 s without input. [select] is the selection seam a Bedrock form can call.
 */
class RingService(private val plugin: Plugin, private val magic: MagicSystem) : Listener {

    private class State {
        var open = false
        var page = 0
        var lastInput = 0L
        var lastToggle = 0L
        var lastCast = 0L
    }

    private val states = ConcurrentHashMap<UUID, State>()

    fun start() {
        plugin.server.scheduler.runTaskTimer(plugin, Runnable { refresh() }, 20L, 20L)
    }

    fun isOpen(p: Player): Boolean = states[p.uniqueId]?.open == true

    private fun state(p: Player): State = states.computeIfAbsent(p.uniqueId) { State() }

    /** Selects the spell in a ring slot; false when the slot holds no spell the player knows. */
    fun select(p: Player, page: Int, pos: Int): Boolean {
        val d = magic.players.data(p)
        if (d?.slot(page, pos) == null) return false
        d.select(page, pos)
        return true
    }

    // ── drawing ──

    private fun refresh() {
        val now = System.currentTimeMillis()
        for ((id, s) in states) {
            if (!s.open) continue
            val p = plugin.server.getPlayer(id) ?: continue
            if (now - s.lastInput > IDLE_CLOSE_MS || !magic.wands.holdsWand(p)) close(p)
            else draw(p, s) // cooldown shading changes while it is open
        }
    }

    private fun open(p: Player, s: State) {
        magic.cast.charges().cancel(p, true) // opening the ring cancels a charge (spec §3.2)
        s.open = true
        val d = magic.players.data(p)
        if (d != null && d.selectedPage >= 0) s.page = d.selectedPage
        draw(p, s)
    }

    fun close(p: Player) {
        val s = states[p.uniqueId]
        if (s != null && s.open) {
            s.open = false
            p.clearTitle()
        }
    }

    private fun draw(p: Player, s: State) {
        val d = magic.players.data(p) ?: return
        p.showTitle(Title.title(ringTitle(p, s, d), Component.empty(), Title.Times.times(Duration.ZERO, Duration.ofSeconds(10), Duration.ZERO)))
        val sel = d.selected
        val spell = sel?.let { magic.stores.spell(it) }
        val page = (s.page + 1).toString()
        if (sel == null || spell == null) {
            MagicText.actionBar(p, "bar.ring_none", "%page%", page)
            return
        }
        val tier = spell.at(d.level(sel))
        MagicText.actionBar(p, if (spell.maxLevel() > 1) "bar.ring_level" else "bar.ring", "%spell%", spell.name(),
            "%cost%", MagicRules.manaText(tier.manaCost()), "%page%", page, "%level%", tier.level.toString())
    }

    /** The ring of the shown page: each slot's icon, selection, shade (can't be cast now) and key. */
    private fun ringTitle(p: Player, s: State, d: MagicData): Component {
        val now = System.currentTimeMillis()
        val wandSlot = p.inventory.heldItemSlot
        val slots = (0 until MagicRules.SLOTS).map { pos ->
            val id = d.slot(s.page, pos)
            val spell = id?.let { magic.stores.spell(it) }
            var icon = -1
            var shaded = false
            if (id != null && spell != null) {
                val g = if (spell.icon.isBlank()) null else magic.glyph(spell.icon)
                if (g != null && "icon" == g.kind && g.codepoint > 0) icon = g.codepoint
                shaded = d.cooldownLeft(id, now) > 0 || d.mana < spell.at(d.level(id)).manaCost()
            }
            val selected = spell != null && d.selectedPage == s.page && d.selectedPos == pos
            RingLayout.Slot(icon, selected, shaded, MagicRules.keyOf(pos, wandSlot))
        }
        val ring = Component.text()
        for (part in RingLayout.parts(slots)) ring.append(Component.text(part.text).font(Key.key("wos", part.font)))
        return ring.build().color(NamedTextColor.WHITE).shadowColor(ShadowColor.none())
    }

    // ── inputs ──

    private fun active(p: Player): Boolean = magic.wands.holdsWand(p) && magic.players.data(p) != null

    @EventHandler(priority = EventPriority.LOWEST)
    fun onInteract(e: PlayerInteractEvent) {
        val p = e.player
        if (e.hand != EquipmentSlot.HAND || !active(p)) return
        val s = state(p)
        val now = System.currentTimeMillis()
        when (e.action) {
            Action.RIGHT_CLICK_AIR, Action.RIGHT_CLICK_BLOCK -> {
                e.isCancelled = true
                if (now - s.lastToggle < DOUBLE_EVENT_MS) return // a block click and an air click for one press
                s.lastToggle = now
                s.lastInput = now
                if (p.isSneaking) {
                    close(p)
                    magic.spellbook.open(p)
                } else if (s.open) {
                    close(p)
                } else {
                    open(p, s)
                }
            }
            Action.LEFT_CLICK_AIR, Action.LEFT_CLICK_BLOCK -> {
                e.isCancelled = true
                cast(p, s)
            }
            else -> {}
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onAttack(e: EntityDamageByEntityEvent) {
        val p = e.damager as? Player ?: return
        if (!active(p)) return
        if (e.cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK && e.cause != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return
        e.isCancelled = true
        cast(p, state(p))
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onBlockDamage(e: BlockDamageEvent) {
        if (active(e.player)) e.isCancelled = true // the wand never breaks blocks
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onHeld(e: PlayerItemHeldEvent) {
        val p = e.player
        val s = states[p.uniqueId]
        if (s == null || !s.open || !active(p)) return
        e.isCancelled = true // the wand stays in hand; the key picks a slot
        val pos = MagicRules.posOf(e.newSlot, e.previousSlot)
        if (pos < 0) return
        s.lastInput = System.currentTimeMillis()
        if (!select(p, s.page, pos)) {
            p.playSound(p.location, Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f)
            draw(p, s)
            return
        }
        p.playSound(p.location, Sound.UI_BUTTON_CLICK, 0.5f, 1.4f)
        draw(p, s)
        val picked = s.lastInput
        plugin.server.scheduler.runTaskLater(plugin, Runnable {
            if (s.open && s.lastInput == picked) close(p) // the pick stays visible a moment
        }, 8L)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onSwap(e: PlayerSwapHandItemsEvent) {
        val p = e.player
        if (!active(p)) return
        e.isCancelled = true // F never swaps the wand away
        val s = state(p)
        if (!s.open) return
        s.page = (s.page + 1) % MagicRules.PAGES
        s.lastInput = System.currentTimeMillis()
        p.playSound(p.location, Sound.ITEM_BOOK_PAGE_TURN, 0.6f, 1.2f)
        draw(p, s)
    }

    @EventHandler
    fun onQuit(e: PlayerQuitEvent) {
        states.remove(e.player.uniqueId)
    }

    private fun cast(p: Player, s: State) {
        val now = System.currentTimeMillis()
        if (now - s.lastCast < DOUBLE_EVENT_MS) return // an attack and a swing for one click
        s.lastCast = now
        if (magic.cast.clicks().offer(p.uniqueId, p.isSneaking)) {
            close(p)
            return
        }
        if (s.open) close(p)
        val spell = magic.players.data(p)?.selected?.let { magic.stores.spell(it) }
        if (spell == null) {
            MagicText.actionBar(p, "cast.none")
            return
        }
        val r = magic.cast.cast(p, spell, CastService.Mode.PLAYER)
        magic.cast.explain(p, spell, r)
    }

    private companion object {
        const val IDLE_CLOSE_MS = 6000L
        const val DOUBLE_EVENT_MS = 150L
    }
}
