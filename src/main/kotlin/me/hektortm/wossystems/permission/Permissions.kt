package me.hektortm.wossystems.permission

/**
 * Every node Systems checks. Each one is declared, with a description, in
 * plugin.yml's permissions section (PluginYmlTest keeps the two equal); WoSCore
 * sends that list to wos-api, where the portal shows it.
 */
enum class Permissions(val permission: String) {

    CITEM_GIVE("citem.give"),
    CITEM_REMOVE("citem.remove"),
    CITEM_INFO("citem.info"),
    CITEM_VALUE("citem.value"),

    INTER_BIND("interaction.bind"),
    INTER_UNBIND("interaction.unbind"),
    INTER_TRIGGER("interaction.trigger"),
    INTER_INFO("interaction.info"),

    GUI_OPEN("gui.open"),
    GUI_PLAYERVIEW("gui.playerview"),

    CSCREEN_OPEN("cscreen.open"),
    CSCREEN_CLOSE("cscreen.close"),

    TIMERS_START("timers.start"),
    TIMERS_STOP("timers.stop"),
    TIMERS_CANCEL("timers.cancel"),
    TIMERS_RESETBEST("timers.resetbest"),
    TIMERS_VIEW("timers.view"),

    LEADERBOARD_LOCK("leaderboard.lock"),
    LEADERBOARD_UNLOCK("leaderboard.unlock"),
    LEADERBOARD_RESET("leaderboard.reset"),
    LEADERBOARD_END("leaderboard.end"),
    LEADERBOARD_SHOW("leaderboard.show"),

    MAIL_USE("mail.use"),
    MAIL_SEND("mail.send"),
    MAIL_ADMIN_SEND("mail.admin.send"),
    MAIL_ADMIN_VIEW("mail.admin.view"),

    DEBUG_USE("debug.use"),
    WOSHELP_USE("woshelp.use"),
    // Hides /wos from players' tab completion (default false); the command refuses every
    // non-console sender whatever their permissions (WosConsoleCommand).
    WOS_CONSOLE("wos.console"),

    // Magic (spec 2026-10-19-magic-system-design §10).
    SPELL_LEARN("spell.learn"),
    SPELL_CAST("spell.cast"),
    SPELL_TEST("spell.test"),
    SPELL_LIST("spell.list"),
    SPELL_PROGRESS("spell.progress"),
    MANA_SET("mana.set"),
    WAND_GIVE("wand.give"),
    WAND_MANAGE("wand.manage"),

    STATS_GIVE("stats.modify.give"),
    STATS_TAKE("stats.modify.take"),
    STATS_SET("stats.modify.set"),
    STATS_RESET("stats.modify.reset"),
    STATS_VIEW("stats.view"),

    STATS_GLOBAL_GIVE("stats_global.modify.give"),
    STATS_GLOBAL_TAKE("stats_global.modify.take"),
    STATS_GLOBAL_SET("stats_global.modify.set"),
    STATS_GLOBAL_RESET("stats_global.modify.reset"),
    STATS_GLOBAL_VIEW("stats_global.view"),

    UNLOCKABLE_GIVE("unlockable.modify.give"),
    UNLOCKABLE_TAKE("unlockable.modify.take"),

    BALANCE_SELF("economy.balance.self"),
    BALANCE_OTHERS("economy.balance.others"),

    ECONOMY_GIVE("economy.modify.give"),
    ECONOMY_TAKE("economy.modify.take"),
    ECONOMY_SET("economy.modify.set"),
    ECONOMY_RESET("economy.modify.reset"),
    ECONOMY_RANDOM("economy.modify.random"),
    ECONOMY_CURRENCIES("economy.modify.currencies"),
    ECONOMY_COINFLIP("economy.coinflip"),

    ECONOMY_PAY("economy.pay"),
    ECONOMY_BALTOP("economy.baltop"),

    NICK_REQUEST_SEND("nick.request.send"),
    NICK_REQUEST_VIEW("nick.request.view"),
    NICK_RESERVE("nick.reserve"),
    NICK_UNRESERVE("nick.unreserve"),
    NICK_RESET("nick.reset"),

    CHAT_MSG("chat.msg"),

    MODERATION_HISTORY("moderation.history"),
    MODERATION_NOTE("moderation.note"),
    MODERATION_WARN("moderation.warn"),
    MODERATION_KICK("moderation.kick"),
    MODERATION_MUTE("moderation.mute"),
    MODERATION_BAN("moderation.ban"),
    MODERATION_PERMANENT("moderation.permanent"),
    MODERATION_REVOKE("moderation.revoke"),
    MODERATION_NOTIFY("moderation.notify"),
    MODERATION_EXEMPT("moderation.exempt"),
    MODERATION_IP("moderation.ip"),
    REPORT_USE("report.use"),
    

    COSMETIC_TAKE("cosmetic.take"),
    COSMETIC_GIVE("cosmetic.give"),
    COSMETIC_SET("cosmetic.set"),

    DIALOG_TRIGGER("dialog.trigger"),
    DIALOG_CLOSE("dialog.close"),

    LOOTTABLE_GIVE("loottable.give"),
    LOOTTABLE_CHEST("loottable.chest"),

    COOLDOWNS_GIVE("cooldowns.give"),
    COOLDOWNS_REMOVE("cooldowns.remove"),
    COOLDOWNS_VIEW("cooldowns.view"),

    QUEST_ADMIN_START("quest.admin.start"),

    FISHING_JOURNAL("fishing.journal"),
    FISHING_RESET("fishing.reset"),
}
