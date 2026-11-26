package me.hektortm.wossystems.systems.stats.cmd.sub.globalstats;

import me.hektortm.wossystems.systems.stats.cmd.GlobalStatCommand;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import org.bukkit.command.CommandSender;

public class GlobalHelpCommand extends SubCommand {
    private final GlobalStatCommand cmd;

    public GlobalHelpCommand(GlobalStatCommand cmd) {
        this.cmd = cmd;
    }


    @Override
    public String getName() {
        return "help";
    }

    @Override
    public Permissions getPermission() {
        return null;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        cmd.globalStatsHelp(sender);
    }
}
