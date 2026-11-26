package me.hektortm.wossystems.systems.cosmetic.cmd.sub;

import me.hektortm.wossystems.systems.cosmetic.cmd.CosmeticCommand;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import org.bukkit.command.CommandSender;

public class Help extends SubCommand {
    private final CosmeticCommand cmd;

    public Help(CosmeticCommand cmd) {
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
        cmd.cosmeticHelp(sender);
    }
}
