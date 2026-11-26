package me.hektortm.wossystems.systems.interactions.model;

import me.hektortm.wossystems.database.BaseEntity;
import me.hektortm.wossystems.database.annotation.Table;
import org.bukkit.Location;

import java.util.List;

/**
 * The interactions table only stores the id.
 * Actions, holograms, displays, particles, bound blocks and NPCs are loaded
 * from their own child tables via joins.
 */
@Table("interactions")
public class Interaction extends BaseEntity {

    // These are loaded via child-table joins, not stored in the interactions row.
    private final List<InteractionAction>   actions;
    private final List<InteractionHologram> holograms;
    private final List<InteractionDisplay>  displays;
    private final List<InteractionParticles> particles;
    private final List<Location>            blockLocations;
    private final List<Integer>             npcIDs;

    public Interaction(String interactionId, List<InteractionAction> actions, List<InteractionHologram> holograms, List<InteractionDisplay> displays, List<InteractionParticles> particles, List<Location> blockLocations, List<Integer> npcIDs) {
        super(interactionId);
        this.actions        = actions;
        this.holograms      = holograms;
        this.displays       = displays;
        this.particles      = particles;
        this.blockLocations = blockLocations;
        this.npcIDs         = npcIDs;
    }

    public String getInteractionId()             { return getId();         }
    public List<InteractionAction> getActions()   { return actions;         }
    public List<InteractionHologram> getHolograms(){ return holograms;     }
    public List<InteractionDisplay> getDisplays() { return displays;      }
    public List<InteractionParticles> getParticles(){ return particles;    }
    public List<Location> getBlockLocations()    { return blockLocations;  }
    public List<Integer> getNpcIDs()             { return npcIDs;          }

    /**
     * True when one of the displays runs the interaction itself (by being
     * walked into or clicked): then clicking the bound block or NPC does
     * nothing. It counts whether or not that display is currently shown.
     */
    public boolean isTouchOnly() {
        return displays.stream().anyMatch(d -> d.getSettings().touch().enabled());
    }
}
