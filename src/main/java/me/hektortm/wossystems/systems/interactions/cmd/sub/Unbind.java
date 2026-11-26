package me.hektortm.wossystems.systems.interactions.cmd.sub;

import me.hektortm.wossystems.database.DAOHub;
import me.hektortm.wossystems.systems.interactions.BlockChecks;
import me.hektortm.wossystems.permission.PermissionUtil;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import me.hektortm.wosCore.Utils;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class Unbind extends SubCommand {
    private final DAOHub hub;

    public Unbind(DAOHub hub) {
        this.hub = hub;
    }

    @Override
    public String getName() {
        return "unbind";
    }

    @Override
    public Permissions getPermission() {
        return Permissions.INTER_UNBIND;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if(!PermissionUtil.isPlayer(sender)) return;
        Player p = (Player) sender;

        Location loc = BlockChecks.getTargetBlock(p);
        if (BlockChecks.isBlockAir(loc.getBlock(), p)) return;

        if (hub.getInteractionDAO().unbindBlock(loc))
            Utils.success(sender, "interactions", "unbind");
        else
            Utils.error(sender, "interactions", "error.failed", "%param%", "unbind interaction from Block");
    }
}
