package me.hektortm.wossystems.systems.loottables.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.loottables.model.LoottableItemType
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import java.util.concurrent.ThreadLocalRandom

/**
 * `/loottable chest <rows> <player> <id>`: opens a chest of `rows` rows for an online player,
 * filled with one roll of the table's custom items at random slots.
 */
class Chest(private val hub: DAOHub) : SubCommand() {

    override val name: String
        get() = "chest"

    override val permission: Permissions
        get() = Permissions.LOOTTABLE_CHEST

    override fun arguments(): List<TabArg> = listOf(TabArg.of("1", "2", "3", "4", "5", "6"), TabArg.PLAYER, TabArg.content("loottables"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 3) {
            Utils.info(sender, "loottables", "info.usage.chest")
            return
        }
        val rows = args[0].toIntOrNull()
        if (rows == null) {
            Utils.error(sender, "loottables", "info.not-number")
            return
        }
        if (rows > 6 || rows < 1) {
            Utils.info(sender, "loottables", "info.invalid-rows")
            return
        }

        val target = Bukkit.getPlayer(args[1])
        val id = args[2]
        if (target == null) {
            Utils.error(sender, "general", "error.online")
            return
        }
        if (hub.loottablesDAO.getLoottable(id) == null) {
            Utils.error(sender, "loottables", "error.not-found", "%id%", id)
            return
        }

        target.openInventory(getChest(rows, id, target))
        Utils.success(sender, "loottables", "chest", "%id%", id, "%player%", target.name)
    }

    @Suppress("DEPRECATION") // legacy-text inventory title, as before
    private fun getChest(rows: Int, id: String, target: Player): Inventory {
        val lt = hub.loottablesDAO.getLoottable(id)!!
        val itemStacks = ArrayList<ItemStack>()
        for (item in lt.getRandomItems(lt.amount)) {
            if (item.type != LoottableItemType.CITEM) continue
            val i = WoSSystems.getInstance().citemManager.personalize(hub.citemDAO.getCitem(item.value), target)
            if (i == null) {
                Utils.error(target, "loottables", "error.item", "%id%", item.value)
                continue
            }
            i.amount = item.parameter
            itemStacks.add(i)
        }

        val size = rows * 9
        val inv = Bukkit.createInventory(null, size, Utils.parseColorCodeString(lt.name))
        for (item in itemStacks) {
            var r = ThreadLocalRandom.current().nextInt(size)
            while (inv.getItem(r) != null) r = ThreadLocalRandom.current().nextInt(size)
            inv.setItem(r, item)
        }
        return inv
    }
}
