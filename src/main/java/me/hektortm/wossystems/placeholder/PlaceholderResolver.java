package me.hektortm.wossystems.placeholder;

import me.hektortm.wossystems.util.Parsers;
import me.hektortm.wossystems.WoSSystems;
import me.hektortm.wossystems.database.DAOHub;
import me.hektortm.wossystems.systems.interactions.model.InteractionKey;
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Fills in {@code {placeholder}} tokens with live values, for one player. Used
 * by every text the systems show: action commands ({@code send_message},
 * titles, console commands …), GUI titles / names / lore / models / tooltips / player heads, dialogs, holograms
 * and quest messages.
 *
 * <ul>
 *   <li>{@code {player_name}}, {@code {player_nick}} (the nickname, else the name), {@code {player_uuid}}</li>
 *   <li>{@code {player_cosmetic.<type>}}: the equipped cosmetic (title, badge)</li>
 *   <li>{@code {stats.amount:<id>}}, {@code {stats.max:<id>}}: the player's stat, its max</li>
 *   <li>{@code {global_stats.amount:<id>}}, {@code {global_stats.max:<id>}}</li>
 *   <li>{@code {economy.balance:<currency>}}: the player's balance</li>
 *   <li>{@code {cooldowns.duration:<id>}} ({@code HH:MM:SS} left), {@code {cooldowns.seconds:<id>}}</li>
 *   <li>{@code {cooldowns.local_duration:<id>}}, {@code {cooldowns.local_seconds:<id>}}: the cooldown at
 *       one bound block / NPC; only where that binding is known (an interaction's holograms and commands)</li>
 *   <li>{@code {timers.duration|seconds|best|last:<id>}}: the running timer ({@code m:ss.cc} / whole
 *       seconds), the player's best time, the run that stopped last; empty when there is none</li>
 *   <li>{@code {leaderboard.name|uuid|value:<id>:<rank>}}, {@code {leaderboard.lines|locked|rank:<id>}}:
 *       a leaderboard as this server last read it ({@code LeaderboardPlaceholders})</li>
 *   <li>{@code {citems.name|lore|material|model|tooltip:<id>}}: a custom item's data</li>
 *   <li>{@code {<constant id>}}: a constant's value (which may hold placeholders itself)</li>
 * </ul>
 *
 * <p>Then calculations in braces are worked out ({@link Maths}):
 * {@code {{stats.amount:a} + {stats.amount:b}}} becomes the sum.</p>
 *
 * <p>Unknown tokens, and player tokens without a player, are left as written.
 * All lookups read loaded data (no API calls), so this is cheap on the main thread.</p>
 */
public class PlaceholderResolver {
    /** How deep constants may hold placeholders of other constants (stops loops). */
    private static final int MAX_DEPTH = 3;

    private final WoSSystems plugin = WoSSystems.getPlugin(WoSSystems.class);
    private final DAOHub hub;

    /**
     * @param hub the DAO hub used to access all data sources
     */
    public PlaceholderResolver(DAOHub hub) {
        this.hub = hub;
    }

    /**
     * {@code input} with its placeholders filled in for {@code player}.
     *
     * @param input  text with {@code {placeholder}} tokens (null stays null)
     * @param player whose values player tokens show; null leaves them as written
     */
    public String resolvePlaceholders(String input, @Nullable Player player) {
        return Maths.fill(resolve(input, player, null, 0));
    }

    /**
     * As {@link #resolvePlaceholders(String, Player)}, at one bound block / NPC:
     * {@code {cooldowns.local_duration|local_seconds:<id>}} then show the
     * player's cooldown there. Without a binding they stay as written.
     */
    public String resolvePlaceholders(String input, @Nullable Player player, @Nullable InteractionKey binding) {
        return Maths.fill(resolve(input, player, binding, 0));
    }

    /** Lines with their placeholders filled in; a multi-line value (like lore) adds lines. */
    public List<String> resolveLines(List<String> lines, @Nullable Player player) {
        List<String> out = Placeholders.replaceLines(lines, token -> value(token, player, null, 0));
        out.replaceAll(Maths::fill);
        return out;
    }

    private String resolve(String input, @Nullable Player player, @Nullable InteractionKey binding, int depth) {
        return Placeholders.replace(input, token -> value(token, player, binding, depth));
    }

    @Nullable
    private String glyph(String id) {
        me.hektortm.wossystems.systems.resourcepack.Glyph g = hub.getGlyphDAO().get(id);
        return g == null ? null : g.character();
    }

    @Nullable
    private static String shift(String arg) {
        try {
            return me.hektortm.wossystems.systems.resourcepack.Shift.of(Integer.parseInt(arg));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The token's value, or null if unknown. */
    @Nullable
    private String value(Placeholders.Token token, @Nullable Player player, @Nullable InteractionKey binding, int depth) {
        if (token.isBare()) return bare(token.raw(), player, binding, depth);
        return switch (token.namespace()) {
            case "player_cosmetic" -> player == null ? null : cosmetic(token.key(), player);
            case "stats" -> player == null || token.id() == null ? null : stat(token.key(), token.id(), player);
            case "global_stats" -> token.id() == null ? null : globalStat(token.key(), token.id());
            case "economy" -> player == null || token.id() == null || !"balance".equals(token.key()) ? null
                    : String.valueOf(plugin.getEcoManager().getCurrencyBalance(player.getUniqueId(), token.id()));
            case "cooldowns" -> player == null || token.id() == null ? null : cooldown(token.key(), token.id(), player, binding);
            case "leaderboard" -> token.id() == null ? null : me.hektortm.wossystems.systems.leaderboards.LeaderboardPlaceholders.value(
                    token.key(), token.id(), hub.getLeaderboardDAO()::get, hub.getLeaderboardDAO()::board, hub.getLeaderboardDAO()::rankOf,
                    player == null ? null : player.getUniqueId());
            case "timers" -> player == null || token.id() == null ? null : me.hektortm.wossystems.systems.timers.TimerPlaceholders.value(token.key(),
                    hub.getTimerDAO().runningMillis(player, token.id()), hub.getTimerDAO().best(player, token.id()),
                    hub.getTimerDAO().lastRun(player, token.id()));
            // A custom item's name and lore are stored as typed, so their own placeholders are filled in here.
            case "citems" -> token.id() == null ? null : nested(citem(token.key(), token.id()), player, binding, depth);
            case "spells" -> player == null || token.id() == null || plugin.getMagic() == null ? null : spell(token.key(), token.id(), player);
            case "glyph" -> glyph(token.id());
            case "text" -> hub.getGlyphDAO().sheetText(token.key(), token.id());
            case "shift" -> shift(token.id());
            default -> null;
        };
    }

    /** A value that may hold placeholders itself (a constant, a custom item's lore), filled in up to {@link #MAX_DEPTH}. */
    @Nullable
    private String nested(@Nullable String value, @Nullable Player player, @Nullable InteractionKey binding, int depth) {
        return value == null || depth >= MAX_DEPTH ? value : resolve(value, player, binding, depth + 1);
    }

    private String bare(String name, @Nullable Player player, @Nullable InteractionKey binding, int depth) {
        switch (name) {
            case "player_name": return player == null ? null : player.getName();
            case "player_uuid": return player == null ? null : player.getUniqueId().toString();
            case "mana":
            case "mana_max":
            case "mana_regen":
            case "spell_selected":
            case "wand_color":
                return player == null || plugin.getMagic() == null ? null : magic(name, player);
            case "player_nick": {
                if (player == null) return null;
                String nick = hub.getNicknameDAO().getNickname(player.getUniqueId());
                return nick == null || nick.isBlank() ? player.getName() : nick.replace("_", " ");
            }
            default: {
                Constant constant = hub.getConstantDAO().getConstant(name);
                return constant == null ? null : nested(constant.getValue(), player, binding, depth);
            }
        }
    }

    /** The magic placeholders (spec §4, §9): mana, max, regen per second, the selected spell's name, the wand colour. */
    private String magic(String name, Player player) {
        var m = plugin.getMagic();
        var d = m.players().data(player);
        if (d == null) return "";
        switch (name) {
            case "mana": return me.hektortm.wossystems.systems.magic.MagicRules.manaText(d.mana());
            case "mana_max": return me.hektortm.wossystems.systems.magic.MagicRules.manaText(d.max());
            case "mana_regen": return java.math.BigDecimal.valueOf(d.regen()).stripTrailingZeros().toPlainString();
            case "spell_selected": {
                String id = d.selected();
                var spell = id == null ? null : m.stores().spell(id);
                return spell == null ? "" : spell.name();
            }
            default: return d.wand() == null ? "" : d.wand().color();
        }
    }

    /**
     * {@code {spells.<key>:<spell>}}: the player's {@code level} (0 when they don't know it),
     * {@code xp} towards the next level, the spell's {@code name}, and {@code cooldown}
     * (whole seconds left, 0 when ready).
     */
    @Nullable
    private String spell(String key, String id, Player player) {
        var m = plugin.getMagic();
        var d = m.players().data(player);
        switch (key) {
            case "level": return String.valueOf(d == null || !d.knows(id) ? 0 : d.level(id));
            case "xp": return d == null || !d.knows(id) ? "0"
                    : java.math.BigDecimal.valueOf(d.progress(id).xp()).stripTrailingZeros().toPlainString();
            case "name": {
                var spell = m.stores().spell(id);
                return spell == null ? "" : spell.name();
            }
            case "cooldown": return String.valueOf(d == null ? 0 : (d.cooldownLeft(id, System.currentTimeMillis()) + 999) / 1000);
            default: return null;
        }
    }

    private String cosmetic(String key, Player player) {
        try {
            CosmeticType type = CosmeticType.valueOf(key.toUpperCase(Locale.ROOT));
            String display = hub.getCosmeticsDAO().getCurrentCosmetic(player, type);
            return display == null ? "" : display;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String stat(String key, String id, Player player) {
        return switch (key) {
            case "amount" -> String.valueOf(plugin.getStatsManager().getPlayerStat(player.getUniqueId(), id));
            case "max" -> String.valueOf(plugin.getStatsManager().getStatMax(id));
            default -> null;
        };
    }

    private String globalStat(String key, String id) {
        return switch (key) {
            case "amount" -> String.valueOf(plugin.getStatsManager().getGlobalStatValue(id));
            case "max" -> String.valueOf(plugin.getStatsManager().getGlobalStatMax(id));
            default -> null;
        };
    }

    private String cooldown(String key, String id, Player player, @Nullable InteractionKey binding) {
        boolean local = key.startsWith("local_");
        if (local && binding == null) return null; // no binding here: left as written
        Long seconds = local ? hub.getCooldownDAO().getRemainingLocalSeconds(player, id, binding)
                : hub.getCooldownDAO().getRemainingSeconds(player, id);
        long left = seconds == null ? 0 : seconds;
        return switch (local ? key.substring("local_".length()) : key) {
            case "duration" -> Parsers.formatCooldownTime(left);
            case "seconds" -> String.valueOf(left);
            default -> null;
        };
    }

    private String citem(String key, String id) {
        ItemStack item = hub.getCitemDAO().getCitem(id);
        if (item == null) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return "material".equals(key) ? item.getType().toString() : "";
        return switch (key) {
            case "name" -> meta.hasDisplayName() ? meta.getDisplayName() : "";
            case "lore" -> meta.getLore() == null ? "" : String.join("\n", meta.getLore());
            case "material" -> item.getType().toString();
            case "model" -> meta.getItemModel() != null ? meta.getItemModel().getKey() : "";
            case "tooltip" -> meta.getTooltipStyle() != null ? meta.getTooltipStyle().getKey() : "";
            default -> null;
        };
    }
}
