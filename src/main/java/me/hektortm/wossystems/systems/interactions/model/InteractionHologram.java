package me.hektortm.wossystems.systems.interactions.model;

import me.hektortm.wossystems.database.annotation.Column;
import me.hektortm.wossystems.database.annotation.Table;

import java.util.List;

@Table("inter_holograms")
public class InteractionHologram {

    /** FK → interactions.id */
    @Column(name = "interaction_id", primaryKey = true, notNull = true)
    private final String interactionId;

    @Column(name = "hologram_id")
    private final int hologramID;

    @Column(name = "description")
    private final String description;

    @Column(notNull = true)
    private final String behaviour; // "break" or "continue"

    @Column(name = "matchtype", notNull = true)
    private final String matchType; // "all" or "one"

    @Column(type = "TEXT", notNull = true)
    private final List<String> hologram;

    @Column(type = "JSON", name="settings" )
    private final String settings;

    public InteractionHologram(String interactionId, int hologramID, String description, String behaviour, String matchType, List<String> hologram, String settings) {
        this.interactionId = interactionId;
        this.hologramID    = hologramID;
        this.description = description;
        this.behaviour     = behaviour;
        this.matchType     = matchType;
        this.hologram      = hologram;
        this.settings = settings;
    }

    public String getInteractionId()   { return interactionId; }
    public int getHologramID()         { return hologramID;    }
    public String getBehaviour()       { return behaviour;     }
    public String getMatchType()       { return matchType;     }
    public List<String> getHologram()  { return hologram;      }
    public String getSettings()        { return settings;      }
}
