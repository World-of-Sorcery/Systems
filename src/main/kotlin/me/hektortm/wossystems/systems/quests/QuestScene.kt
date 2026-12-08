package me.hektortm.wossystems.systems.quests

import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.quests.model.QuestDef
import me.hektortm.wossystems.systems.quests.model.QuestNode
import org.bukkit.entity.Player

/**
 * What the player's runs show in the world right now: over each waiting click
 * step a hologram and a pointer, the displays a sequence left standing, and a
 * waypoint towards a Wait for node's place. Drawn once a second and after
 * every change; whatever is no longer wanted goes.
 */
internal object QuestScene {

    fun draw(e: QuestEngine, p: Player, runs: Collection<QuestRun>) {
        val keep = HashSet<String>()
        for (run in runs) {
            val def = e.defOf(run)
            if (def == null || !run.running) continue
            for (id in run.active) {
                val n = def.node(id) ?: continue
                if (n.isKind("click")) click(e, p, run, n, keep)
                if (n.isKind("wait_for")) waypoint(e, p, n)
            }
            displays(e, p, run, def, keep)
        }
        e.visuals.retain(p, keep)
    }

    private fun click(e: QuestEngine, p: Player, run: QuestRun, n: QuestNode, keep: MutableSet<String>) {
        val anchor = run.anchor
        val atAnchor = n.flag("anchor", true) && anchor != null
        val target = (if (atAnchor) QuestPlaces.ofKey(anchor) else e.places.nearest(p, n.str("target"))) ?: return
        val npc = atAnchor && anchor.startsWith("npc:")
        val key = run.questId + ":" + n.id + ":holo"
        val over = if (npc) target.clone().add(0.0, 2.4, 0.0) else target.clone().add(0.5, 1.7, 0.5)
        e.visuals.hologram(p, key, over, "&e" + QuestRules.hologram(n, run.count(n.id)))
        keep.add(key)
        if (n.flag("pointer", true)) e.visuals.pointer(p, if (npc) target.clone().add(-0.5, 0.8, -0.5) else target)
    }

    private fun waypoint(e: QuestEngine, p: Player, n: QuestNode) {
        val interaction = Json.str(n.`object`("waypoint"), "interaction", "")
        if (interaction.isEmpty()) return
        e.places.nearest(p, interaction)?.let { e.visuals.waypoint(p, it) }
    }

    private fun displays(e: QuestEngine, p: Player, run: QuestRun, def: QuestDef, keep: MutableSet<String>) {
        val anchor = QuestPlaces.ofKey(run.anchor) ?: return
        for (id in run.displays) {
            val settings = def.node(id)?.`object`("display")
            if (settings == null || settings.entrySet().isEmpty()) continue
            val key = run.questId + ":" + id + ":display"
            e.visuals.display(p, key, anchor, settings)
            keep.add(key)
        }
    }

    /** The line a waiting node puts in the tracker; null for nodes that show none. */
    fun trackerLine(e: QuestEngine, run: QuestRun, n: QuestNode): String? =
        when (n.kind) {
            "wait_for" -> {
                val ev = n.`object`("event")
                val target = QuestEvents.target(Json.str(ev, "source", ""), Json.str(ev, "entry", ""),
                    QuestEvents.params(ev), n.integer("count", 1))
                val done = minOf(run.count(n.id).toLong(), target).toInt()
                val own = QuestRules.objective(n, done, target.toInt())
                own.ifEmpty {
                    QuestRules.pretty(Json.str(ev, "source", "")) + " " + QuestRules.pretty(Json.str(ev, "entry", "")) +
                        (if (target > 1) " ($done/$target)" else "")
                }
            }
            "click" -> QuestRules.hologram(n, run.count(n.id))
            "wait" -> "Wait…"
            "run_sequence" -> "Do: " + e.title(n.str("sequence"))
            else -> null
        }
}
