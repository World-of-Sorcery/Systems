package me.hektortm.wossystems.systems.chat.cmd.sub.nick;

import me.hektortm.wossystems.systems.chat.cmd.NicknameCommand;
import me.hektortm.wossystems.command.HelpUtil;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import org.bukkit.command.CommandSender;

public class Help extends SubCommand {

    private final NicknameCommand cmd;

    public Help(NicknameCommand cmd) {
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
        HelpUtil.sendHelp(cmd.permCmds, sender, "nicknames");
    }
}
