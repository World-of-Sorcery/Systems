package me.hektortm.wossystems.systems.chat.cmd.sub.nick;

import me.hektortm.wossystems.WoSSystems;
import me.hektortm.wossystems.systems.chat.NicknameManager;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import me.hektortm.wosCore.Utils;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

public class Request extends SubCommand {
    private final WoSSystems plugin = WoSSystems.getPlugin(WoSSystems.class);
    private final NicknameManager manager = plugin.getNickManager();

    @Override
    public String getName() {
        return "request";
    }

    @Override
    public Permissions getPermission() {
        return Permissions.NICK_REQUEST_SEND;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {

        OfflinePlayer p = (OfflinePlayer) sender;
        String nick = args[0];


        manager.requestNicknameChange(p, nick);
        if (nick.equals("reset")) {
            Utils.successMsg(sender, "nicknames", "nick.request-reset-sent");
            //chatManager.serverChat("Staff", lang.getMessage("chat", "nick.request-reset-receive").replace("%player%", p.getName()));
            return;
        }
        Utils.successMsg(sender, "nicknames", "nick.request-sent");
        //chatManager.serverChat("Staff", lang.getMessage("chat", "nick.request-receive").replace("%player%", p.getName()));
    }
}
