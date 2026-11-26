package me.hektortm.wossystems.systems.stats.cmd.sub.globalstats;

import me.hektortm.wossystems.systems.stats.StatsManager;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import me.hektortm.wosCore.Utils;
import me.hektortm.wossystems.command.TabArg;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import static me.hektortm.wossystems.util.Operations.SET;
import java.util.List;


public class GlobalSetCommand extends SubCommand {
    private final StatsManager manager;

    public GlobalSetCommand(StatsManager manager) {
        this.manager = manager;
    }

    @Override
    public String getName() {
        return "set";
    }

    @Override
    public Permissions getPermission() {
        return Permissions.STATS_GLOBAL_SET;
    }

    @Override
    public List<TabArg> arguments() {
        return List.of(TabArg.content("globalstats"), TabArg.NONE);
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length != 2) {
            Utils.info(sender, "global_stats", "error.usage.set");
            return;
        }



        String id = args[0].toLowerCase();
        long amount = 0;

        if (!manager.getGlobalStats().containsKey(id)) {
            Utils.error(sender, "global_stats", "error.not-found");
            return;
        }

        try {
            amount = Long.parseLong(args[1]);
        } catch (NumberFormatException e) {
            Utils.error(sender, "global_stats", "error.invalid-amount");
            return;
        }

        if (amount < 0) {
            Utils.error(sender, "global_stats", "error.invalid-amount");
            return;
        }

        manager.modifyGlobalStat(id, amount, SET);
        if (sender instanceof Player) {
            Utils.success(sender, "global_stats", "set","%stat%", id, "%amount%", String.valueOf(amount));
        }
    }
}
