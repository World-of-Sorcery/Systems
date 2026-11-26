package me.hektortm.wossystems.systems.stats.cmd.sub.stats;

import me.hektortm.wossystems.systems.stats.cmd.StatsCommand;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import org.bukkit.command.CommandSender;

public class HelpCommand extends SubCommand {
    private final StatsCommand cmd;

    public HelpCommand(StatsCommand cmd) {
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
        cmd.statsHelp(sender);
    }
}
