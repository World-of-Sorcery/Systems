package me.hektortm.wossystems.systems.interactions

import me.hektortm.wosCore.Utils
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.entity.Player

object BlockChecks {

    @JvmStatic
    fun isBlockAir(block: Block, p: Player): Boolean {
        if (block.type == Material.AIR) Utils.error(p, "interactions", "error.block-air")
        return block.type == Material.AIR
    }

    @JvmStatic
    fun getTargetBlock(p: Player): Location {
        val distance = 5.0
        val target = p.getTargetBlock(null, distance.toInt())
        return target.location
    }
}
