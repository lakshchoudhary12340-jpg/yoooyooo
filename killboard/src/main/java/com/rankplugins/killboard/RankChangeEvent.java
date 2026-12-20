package com.rankplugins.killboard;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Fired whenever somebody's rank changes. rank 0 = not in the Top 10.
 * RankWeapons listens to this to hand weapons over.
 */
public class RankChangeEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID id;
    private final String name;
    private final boolean bot;
    private final int oldRank;
    private final int newRank;
    private final UUID killer;

    public RankChangeEvent(UUID id, String name, boolean bot, int oldRank, int newRank, UUID killer) {
        this.id = id;
        this.name = name;
        this.bot = bot;
        this.oldRank = oldRank;
        this.newRank = newRank;
        this.killer = killer;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public boolean isBot() { return bot; }
    public int getOldRank() { return oldRank; }
    public int getNewRank() { return newRank; }
    /** Id of whoever caused the change (null for admin commands). */
    public UUID getKillerId() { return killer; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
