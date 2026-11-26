package me.hektortm.wossystems.systems.economy.cmd.sub;

import me.hektortm.wossystems.systems.economy.cmd.EcoCommand;
import me.hektortm.wossystems.command.HelpUtil;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import org.bukkit.command.CommandSender;

public class HelpCommand extends SubCommand {

    private final EcoCommand cmd;
    public HelpCommand(EcoCommand cmd) {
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
        HelpUtil.sendHelp(cmd.permCmds, sender, "economy");
    }
}
