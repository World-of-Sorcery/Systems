package me.hektortm.wossystems.systems.dialogs.cmd.sub;

import me.hektortm.wossystems.systems.dialogs.cmd.DialogCommand;
import me.hektortm.wossystems.command.HelpUtil;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import org.bukkit.command.CommandSender;

public class Help extends SubCommand {
    private final DialogCommand cmd;

    public Help(DialogCommand cmd) {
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
        HelpUtil.sendHelp(cmd.permCmds, sender, "dialogs");
    }
}
