package me.hektortm.wossystems.database;

import me.hektortm.wossystems.WoSSystems;
import me.hektortm.wossystems.systems.citems.CitemDAO;
import me.hektortm.wossystems.systems.commands.CommandsDAO;
import me.hektortm.wossystems.condition.ConditionDAO;
import me.hektortm.wossystems.placeholder.ConstantDAO;
import me.hektortm.wossystems.systems.cooldowns.CooldownDAO;
import me.hektortm.wossystems.systems.cosmetic.CosmeticsDAO;
import me.hektortm.wossystems.systems.crecipes.CrecipeDAO;
import me.hektortm.wossystems.systems.cscreens.CscreenDAO;
import me.hektortm.wossystems.systems.dialogs.DialogDAO;
import me.hektortm.wossystems.systems.economy.EconomyDAO;
import me.hektortm.wossystems.systems.professions.fishing.FishingDAO;
import me.hektortm.wossystems.systems.resourcepack.GlyphDAO;
import me.hektortm.wossystems.systems.guis.GUIDAO;
import me.hektortm.wossystems.systems.interactions.InteractionDAO;
import me.hektortm.wossystems.systems.leaderboards.LeaderboardDAO;
import me.hektortm.wossystems.systems.loottables.LoottablesDAO;
import me.hektortm.wossystems.systems.chat.NicknameDAO;
import me.hektortm.wossystems.systems.profiles.ProfileDAO;
import me.hektortm.wossystems.systems.stats.StatsDAO;
import me.hektortm.wossystems.systems.time.TimeDAO;
import me.hektortm.wossystems.systems.timers.TimerDAO;
import me.hektortm.wossystems.systems.unlockables.UnlockableDAO;
import me.hektortm.wossystems.systems.quests.QuestStore;
import me.hektortm.wossystems.content.ContentRegistry;
import me.hektortm.wosCore.api.WosApi;
import me.hektortm.wosCore.database.DatabaseManager;

import me.hektortm.wossystems.player.ApiServices;
import me.hektortm.wossystems.player.ApiWriter;
import me.hektortm.wossystems.player.PlayerSessions;

import java.util.UUID;
import java.util.logging.Logger;

/**
 * Central access point for all DAO instances in the WoSSystems plugin.
 *
 * <p>A single {@code DAOHub} is created during plugin startup and held by the
 * main {@link WoSSystems} class.  Every manager and handler that needs database
 * access receives the hub via constructor injection, then calls the appropriate
 * {@code get*DAO()} accessor.</p>
 *
 * <p>Player data is held by {@link PlayerSessions} (loaded at login); the hub
 * also exposes {@link #handleWebhookInvalidation}, which reloads a single
 * content entity when the admin portal signals a change.</p>
 */
public class DAOHub {
    private final WoSSystems plugin = WoSSystems.getInstance();
    private final ContentRegistry content;
    private final PlayerSessions sessions;
    private volatile me.hektortm.wossystems.systems.resourcepack.ResourcePackService resourcePacks;

    private final EconomyDAO economyDAO;
    private final UnlockableDAO unlockableDAO;
    private final StatsDAO statsDAO;
    private final CitemDAO citemDAO;
    private final NicknameDAO nicknameDAO;
    private final ProfileDAO profileDAO;
    private final FishingDAO fishingDAO;
    private final CosmeticsDAO cosmeticsDAO;
    private final ConditionDAO conditionDAO;
    private final InteractionDAO interactionDAO;
    private final GUIDAO guiDAO;
    private final CscreenDAO cscreenDAO;
    private final CooldownDAO cooldownDAO;
    private final TimerDAO timerDAO;
    private final LeaderboardDAO leaderboardDAO;
    private final TimeDAO timeDAO;
    private final ConstantDAO constantDAO;
    private final GlyphDAO glyphDAO;
    private final DialogDAO dialogDAO;
    private final LoottablesDAO loottablesDAO;
    private final CommandsDAO commandsDAO;
    private final CrecipeDAO crecipeDAO;
    private final QuestStore questStore;
    private final me.hektortm.wossystems.systems.magic.MagicStores magicStores;
    private final ApiWriter writer;


    /**
     * Constructs every DAO. Content definitions and player/game state both come
     * from wos-api: content through the {@link ContentRegistry} (registration
     * order = load order: conditions first, because the interaction/GUI stores
     * feed them), player state through {@link PlayerSessions}.
     */
    public DAOHub(DatabaseManager databaseManager, WosApi api, ContentRegistry content) {
        this.content = content;
        Logger log = plugin.getLogger();
        this.sessions = new PlayerSessions(plugin, api);
        ApiServices s = new ApiServices(api, content, sessions, new ApiWriter(api, log, sessions.frozen()), log);

        this.conditionDAO   = new ConditionDAO(content, api);
        this.economyDAO     = new EconomyDAO(s);
        this.unlockableDAO  = new UnlockableDAO(s);
        this.statsDAO       = new StatsDAO(s);
        this.nicknameDAO    = new NicknameDAO(s);
        this.cosmeticsDAO   = new CosmeticsDAO(s);
        this.profileDAO     = new ProfileDAO(s);
        this.fishingDAO     = new FishingDAO(content, api, log);
        this.interactionDAO = new InteractionDAO(s, conditionDAO);
        this.guiDAO         = new GUIDAO(content, api, conditionDAO, log);
        this.cscreenDAO     = new CscreenDAO(content, api, conditionDAO, log);
        this.cooldownDAO    = new CooldownDAO(s);
        this.timerDAO       = new TimerDAO(s);
        this.leaderboardDAO = new LeaderboardDAO(s);
        this.timeDAO        = new TimeDAO(content, api, log);
        this.citemDAO       = new CitemDAO(s);
        this.constantDAO    = new ConstantDAO(content, api, log);
        this.glyphDAO       = new GlyphDAO(content, api, log);
        this.dialogDAO      = new DialogDAO(content, api, log);
        this.loottablesDAO  = new LoottablesDAO(content, api, log);
        this.commandsDAO    = new CommandsDAO(content, api, log);
        this.crecipeDAO     = new CrecipeDAO(content, api, conditionDAO, log);
        this.questStore     = new QuestStore(s);
        this.magicStores    = new me.hektortm.wossystems.systems.magic.MagicStores(s);
        // Mail presets: only their ids are needed in game (tab completion); the API sends them.
        content.register(new me.hektortm.wossystems.content.ContentStore<>("mailpresets", "Mail preset",
                me.hektortm.wossystems.content.ApiSource.flat(api, "/v1/content/mailpresets", "id",
                        j -> me.hektortm.wossystems.content.Json.str(j, "id"), log)));
        this.writer         = s.writer();
    }
    public EconomyDAO getEconomyDAO()           { return economyDAO;        }
    public UnlockableDAO getUnlockableDAO()     { return unlockableDAO;     }
    public StatsDAO getStatsDAO()               { return statsDAO;          }
    public NicknameDAO getNicknameDAO()         { return nicknameDAO;       }
    public CosmeticsDAO getCosmeticsDAO()       { return cosmeticsDAO;      }
    public ProfileDAO getProfileDAO()           { return profileDAO;        }
    public FishingDAO getFishingDAO()           { return fishingDAO;        }
    public ConditionDAO getConditionDAO()       { return conditionDAO;      }
    public InteractionDAO getInteractionDAO()   { return interactionDAO;    }
    public GUIDAO getGuiDAO()                   { return guiDAO;            }
    public CscreenDAO getCscreenDAO()           { return cscreenDAO;        }
    public CooldownDAO getCooldownDAO()         { return cooldownDAO;       }
    public TimerDAO getTimerDAO()               { return timerDAO;          }
    public LeaderboardDAO getLeaderboardDAO()   { return leaderboardDAO;    }
    public TimeDAO getTimeDAO()                 { return timeDAO;           }
    public CitemDAO getCitemDAO()               { return citemDAO;          }
    public ConstantDAO getConstantDAO()         { return constantDAO;       }
    public GlyphDAO getGlyphDAO()               { return glyphDAO;          }
    public DialogDAO getDialogDAO()             { return dialogDAO;         }
    public LoottablesDAO getLoottablesDAO()     { return loottablesDAO;     }
    public CommandsDAO getCommandsDAO()         { return commandsDAO;       }
    public CrecipeDAO getCrecipeDAO()           { return crecipeDAO;        }
    public QuestStore getQuestStore()           { return questStore;        }
    public me.hektortm.wossystems.systems.magic.MagicStores getMagicStores() { return magicStores; }
    /** The ordered writer every DAO uses (magic writes its player data through it too). */
    public ApiWriter getWriter()                { return writer;            }
    public PlayerSessions getSessions()         { return sessions;          }

    /**
     * Handles the portal's cache-invalidation webhook: reloads one content entity
     * from wos-api. Every registered content type is supported (no per-type
     * switch). Blocking — called off the main thread by {@code WebhookServer}.
     */
    public void handleWebhookInvalidation(String type, String id, UUID editorUUID) {
        // A message edited in the portal: every plugin's messages live in WoSCore.
        if ("lang".equals(type)) {
            me.hektortm.wosCore.LangManager.shared().reloadEdits();
            return;
        }
        // A balance changed in the portal: apply the difference to the player's
        // cached balance (on the main thread, like every other balance change).
        if ("player_balance".equals(type)) {
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> economyDAO.applyExternalChange(id));
            return;
        }
        // New mail for a player (who may be online here): the notice and the sound.
        if ("player_mail".equals(type)) {
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                if (plugin.getMailService() != null) plugin.getMailService().arrived(id);
            });
            return;
        }
        // The mailbox's look changed in the portal.
        if ("mail".equals(type)) {
            if (plugin.getMailService() != null) plugin.getMailService().reloadSettings();
            return;
        }
        // A staff member reset their test progress in the portal: reload their session here.
        if ("player_reset".equals(type)) {
            sessions.reloadAfterReset(id);
            return;
        }
        // Resource pack content changed in the portal: one batched refresh of the pack.
        if (type.startsWith("rp")) {
            if (resourcePacks != null) resourcePacks.changed();
            // Glyph changes also reload the glyph store (what {glyph:id} reads). The API
            // serves glyphs only as one list (no /published/<id>), so reload all of them.
            if ("rpglyphs".equals(type)) {
                try {
                    content.store(type).preload();
                } catch (me.hektortm.wosCore.api.ApiException e) {
                    plugin.getLogger().warning("[Content] reload rpglyphs failed: " + e.getMessage());
                }
            }
            return;
        }
        content.reload(type, id, editorUUID);
    }

    /** The resource pack service (set once the plugin has built it; null before that). */
    public void setResourcePacks(me.hektortm.wossystems.systems.resourcepack.ResourcePackService service) {
        this.resourcePacks = service;
    }

    /** The content registry (startup preload readiness, per-type stores). */
    public ContentRegistry getContent() { return content; }
}
