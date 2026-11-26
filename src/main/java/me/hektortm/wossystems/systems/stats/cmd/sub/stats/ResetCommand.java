package me.hektortm.wossystems.systems.stats.cmd.sub.stats;

import me.hektortm.wossystems.systems.stats.StatsManager;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import me.hektortm.wosCore.Utils;
import me.hektortm.wossystems.command.TabArg;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import static me.hektortm.wossystems.util.Operations.RESET;
import java.util.List;


public class ResetCommand extends SubCommand {

    private final StatsManager manager;
    public ResetCommand(StatsManager manager) {
        this.manager = manager;
    }

    @Override
    public String getName() {
        return "reset";
    }

    @Override
    public Permissions getPermission() {
        return Permissions.STATS_RESET;
    }

    @Override
    public List<TabArg> arguments() {
        return List.of(TabArg.PLAYER, TabArg.content("stats"));
    }

    @Override
    public void execute(CommandSender sender, String[] args) {

        if (args.length != 2) {
            Utils.info(sender, "stats", "error.usage.reset", "%type%", "stats");
            return;
        }



        OfflinePlayer p = Bukkit.getOfflinePlayer(args[0]);
        String id = args[1].toLowerCase();

        if (!manager.getStats().containsKey(id)) {
            Utils.error(sender, "stats", "error.not-found");
            return;
        }

        if (!manager.getStats().containsKey(id)) {
            Utils.error(sender, "stats", "error.not-found");
            return;
        }

        manager.modifyStat(p.getUniqueId(), id, 0, RESET);
        if (sender instanceof Player) {
            Utils.success(sender, "stats", "reset", "%player%", p.getName(),"%stat%", id);
        }
    }
}
