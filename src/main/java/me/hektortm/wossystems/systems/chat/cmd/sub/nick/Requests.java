package me.hektortm.wossystems.systems.chat.cmd.sub.nick;

import me.hektortm.wossystems.WoSSystems;
import me.hektortm.wossystems.systems.chat.NicknameManager;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class Requests extends SubCommand {
    private final WoSSystems plugin = WoSSystems.getPlugin(WoSSystems.class);
    private final NicknameManager manager = plugin.getNickManager();


    @Override
    public String getName() {
        return "requests";
    }

    @Override
    public Permissions getPermission() {
        return Permissions.NICK_REQUEST_VIEW;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Player p = (Player) sender;
        manager.openRequestMenu(p);
    }
}
