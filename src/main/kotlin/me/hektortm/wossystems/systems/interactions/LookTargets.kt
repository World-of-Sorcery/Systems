package me.hektortm.wossystems.systems.interactions

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import net.citizensnpcs.api.CitizensAPI
import org.bukkit.FluidCollisionMode
import org.bukkit.Location
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player

/** Whether a player looks at a binding or one of its displays, on the server (see [LookRules]). Main thread. */
object LookTargets {

    /**
     * True while [player] looks at what [value] names ([LookRules.parseTarget]: the binding [key],
     * or a display of the interaction [key] carries) within the distance [parameter] names; null
     * when the check can't be made ([problem] says why) — then both conditions fail. An NPC
     * counts by the box the player sees (a disguised NPC by its look's size), a display by its
     * touch box where it stands (also while hidden).
     */
    fun lookingAt(player: Player, key: InteractionKey?, value: String?, parameter: String?): Boolean? {
        val max = LookRules.maxDistance(parameter) ?: return null
        val target = LookRules.parseTarget(value) ?: return null
        val spot = LookRules.parseKey(key?.key) ?: return null
        val world = player.world
        val eye = player.eyeLocation
        val from = eye.toVector()
        val dir = eye.direction
        if (target != LookRules.Target.Binding) return lookingAtDisplay(player, key!!, spot, target, max)
        return when (spot) {
            is LookRules.Spot.Npc -> {
                val npc = npc(spot) ?: return false
                if (npc.world != world) return false
                val box = WoSSystems.getInstance().interactionManager.npcLooks.box(player, npc)
                val hit = box.rayTrace(from, dir, max) ?: return false
                LookRules.looking(hit.hitPosition.distance(from), wall(eye, max))
            }
            is LookRules.Spot.Block -> {
                if (world.name != spot.world) return false
                // Passable blocks count here: a bound button or flower is the target itself.
                val block = world.rayTraceBlocks(eye, dir, max, FluidCollisionMode.NEVER, false)?.hitBlock ?: return false
                block.x == spot.x && block.y == spot.y && block.z == spot.z
            }
        }
    }

    /** Why [lookingAt] can't check (for `/debug`), or null when it can. */
    fun problem(key: InteractionKey?, value: String?, parameter: String?): String? {
        if (LookRules.maxDistance(parameter) == null) return "bad distance '$parameter'"
        val target = LookRules.parseTarget(value) ?: return "unknown target '$value'"
        if (LookRules.parseKey(key?.key) == null) return "no binding"
        if (target == LookRules.Target.Binding) return null
        val inter = WoSSystems.getInstance().interactionManager.getInteraction(key?.interactionId) ?: return "no interaction"
        if (target is LookRules.Target.Display && inter.displays.none { it.displayID == target.id }) return "no such display ${target.id}"
        return null
    }

    private fun lookingAtDisplay(player: Player, key: InteractionKey, spot: LookRules.Spot, target: LookRules.Target, max: Double): Boolean? {
        val inter = WoSSystems.getInstance().interactionManager.getInteraction(key.interactionId) ?: return null
        val at: Location = when (spot) {
            is LookRules.Spot.Npc -> npc(spot)?.location ?: return false
            is LookRules.Spot.Block -> {
                val w = player.server.getWorld(spot.world) ?: return false
                Location(w, spot.x.toDouble(), spot.y.toDouble(), spot.z.toDouble())
            }
        }
        val anchor = DisplayRules.anchor(spot is LookRules.Spot.Npc, at.x, at.y, at.z)
        val boxes = LookRules.displayBoxes(target, inter.displays.map { it.displayID to it.settings }, anchor) ?: return null
        if (at.world != player.world) return false
        val eye = player.eyeLocation
        val from = DisplaySettings.Vec3(eye.x, eye.y, eye.z)
        val dir = eye.direction.let { DisplaySettings.Vec3(it.x, it.y, it.z) }
        val hit = boxes.mapNotNull { it.rayHit(from, dir, max) }.minOrNull() ?: return false
        return LookRules.looking(hit, wall(eye, max))
    }

    private fun npc(spot: LookRules.Spot.Npc): LivingEntity? =
        CitizensAPI.getNPCRegistry().getById(spot.id)?.takeIf { it.isSpawned }?.entity as? LivingEntity

    /** How far the first solid block is; grass and other things one walks through don't hide a target. */
    private fun wall(eye: Location, max: Double): Double? =
        eye.world.rayTraceBlocks(eye, eye.direction, max, FluidCollisionMode.NEVER, true)
            ?.hitPosition?.distance(eye.toVector())
}
