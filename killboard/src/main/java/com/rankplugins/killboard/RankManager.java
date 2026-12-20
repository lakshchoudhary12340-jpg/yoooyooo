package com.rankplugins.killboard;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Holds the Top 10 ladder and all the rank-stealing rules. */
public final class RankManager {
    public static final int MAX = 10;

    /** Somebody who can fight for a rank: a player or a bot. */
    public record Fighter(UUID id, String name, boolean bot, Entity entity) { }

    /** One saved ladder slot. */
    public record Entry(UUID id, String name, boolean bot) { }

    private final KillBoard plugin;
    private final Store store;
    private final Entry[] slots = new Entry[MAX + 1]; // index 1..10
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Set<String> botNames = new HashSet<>();
    private final Map<UUID, Entity> botEntities = new HashMap<>();
    private final Map<String, Long> pairTimes = new HashMap<>();

    RankManager(KillBoard plugin, Store store) {
        this.plugin = plugin;
        this.store = store;
    }

    // ------------------------------------------------------------------ saving

    void load() {
        ConfigurationSection ranks = store.yml.getConfigurationSection("ranks");
        if (ranks != null) {
            for (String key : ranks.getKeys(false)) {
                try {
                    int rank = Integer.parseInt(key);
                    ConfigurationSection s = ranks.getConfigurationSection(key);
                    if (rank < 1 || rank > MAX || s == null) continue;
                    slots[rank] = new Entry(UUID.fromString(s.getString("id", "")),
                            s.getString("name", "?"), s.getBoolean("bot"));
                } catch (IllegalArgumentException ignored) {
                    // bad line in data.yml, skip it
                }
            }
        }
        ConfigurationSection ks = store.yml.getConfigurationSection("kills");
        if (ks != null) {
            for (String key : ks.getKeys(false)) {
                try {
                    kills.put(UUID.fromString(key), ks.getInt(key));
                } catch (IllegalArgumentException ignored) {
                    // skip
                }
            }
        }
        for (String n : store.yml.getStringList("bots")) botNames.add(n.toLowerCase());
    }

    void flush() {
        store.yml.set("ranks", null);
        for (int i = 1; i <= MAX; i++) {
            if (slots[i] == null) continue;
            store.yml.set("ranks." + i + ".id", slots[i].id().toString());
            store.yml.set("ranks." + i + ".name", slots[i].name());
            store.yml.set("ranks." + i + ".bot", slots[i].bot());
        }
        store.yml.set("kills", null);
        for (Map.Entry<UUID, Integer> e : kills.entrySet()) {
            store.yml.set("kills." + e.getKey(), e.getValue());
        }
        store.yml.set("bots", new ArrayList<>(botNames));
    }

    // ------------------------------------------------------------------ lookups

    public Entry entry(int rank) {
        return (rank < 1 || rank > MAX) ? null : slots[rank];
    }

    public int rankOf(UUID id) {
        for (int i = 1; i <= MAX; i++) {
            if (slots[i] != null && slots[i].id().equals(id)) return i;
        }
        return 0;
    }

    /** 0 = not ranked. Works for players and bots. */
    public int rankOf(Entity e) {
        Fighter f = fighterOf(e);
        return f == null ? 0 : rankOf(f.id());
    }

    public int kills(UUID id) {
        return kills.getOrDefault(id, 0);
    }

    public static UUID botId(String name) {
        return UUID.nameUUIDFromBytes(("killboard-bot:" + name.toLowerCase()).getBytes(StandardCharsets.UTF_8));
    }

    public boolean isBotName(String name) {
        String n = name.toLowerCase();
        if (botNames.contains(n)) return true;
        for (String p : plugin.getConfig().getStringList("bots.name-prefixes")) {
            if (!p.isEmpty() && n.startsWith(p.toLowerCase())) return true;
        }
        return false;
    }

    /** Turns an entity into a Fighter, or null if it can't take part in the ladder. */
    public Fighter fighterOf(Entity e) {
        if (e == null) return null;
        String name = ChatColor.stripColor(e.getName());
        if (name == null || name.isEmpty()) return null;
        boolean bot = isBotName(name) || e.hasMetadata("NPC");
        if (e instanceof Player) {
            return new Fighter(bot ? botId(name) : e.getUniqueId(), name, bot, e);
        }
        if (e instanceof LivingEntity
                && (bot || (plugin.getConfig().getBoolean("bots.count-named-mobs", false) && e.getCustomName() != null))) {
            return new Fighter(botId(name), name, true, e);
        }
        return null;
    }

    /** Finds a fighter by name (online player, registered bot, or known offline player). */
    public Fighter resolve(String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p != null) return fighterOf(p);
        if (botNames.contains(name.toLowerCase())) return new Fighter(botId(name), name, true, null);
        OfflinePlayer op = Bukkit.getOfflinePlayer(name);
        if (op.hasPlayedBefore() || op.isOnline()) {
            return new Fighter(op.getUniqueId(), op.getName() != null ? op.getName() : name, false, null);
        }
        return null;
    }

    /** The live entity of a ladder slot, if it is online/spawned right now. */
    public Entity findEntity(Entry en) {
        Player p = Bukkit.getPlayer(en.id());
        if (p == null) p = Bukkit.getPlayerExact(en.name());
        if (p != null) return p;
        Entity cached = botEntities.get(en.id());
        if (cached != null && cached.isValid()) return cached;
        return null;
    }

    /** Remember the latest entity/name of a fighter. */
    public void seen(Fighter f) {
        if (f.entity() != null && !(f.entity() instanceof Player)) botEntities.put(f.id(), f.entity());
        int r = rankOf(f.id());
        if (r > 0 && !slots[r].name().equals(f.name())) {
            slots[r] = new Entry(f.id(), f.name(), slots[r].bot());
            store.dirty();
        }
    }

    // ------------------------------------------------------------------ the rules

    public void handleKill(Fighter killer, Fighter victim) {
        if (killer.id().equals(victim.id())) return;

        long now = System.currentTimeMillis();
        long window = plugin.getConfig().getLong("anti-farm-seconds", 60) * 1000L;
        String pair = killer.id() + ">" + victim.id();
        Long last = pairTimes.get(pair);
        if (last != null && now - last < window) return;
        pairTimes.put(pair, now);

        seen(killer);
        seen(victim);
        kills.merge(killer.id(), 1, Integer::sum);

        int rk = rankOf(killer.id());
        int rv = rankOf(victim.id());
        Entry ke = new Entry(killer.id(), killer.name(), killer.bot());
        Entry ve = new Entry(victim.id(), victim.name(), victim.bot());

        if (rv > 0) {
            if (rk == 0) {
                // unranked killer takes the victim's rank, victim drops out
                slots[rv] = ke;
                announce("messages.steal", killer, victim, rv);
                fire(ke, 0, rv, killer.id());
                fire(ve, rv, 0, killer.id());
            } else if (rk > rv) {
                // lower ranked killer beats a better rank -> they swap
                slots[rv] = ke;
                slots[rk] = ve;
                announce("messages.steal", killer, victim, rv);
                fire(ke, rk, rv, killer.id());
                fire(ve, rv, rk, killer.id());
            }
            // killer already better than the victim: nothing changes
        } else if (rk == 0 && plugin.getConfig().getBoolean("free-slot-on-kill", true)) {
            int free = firstFree();
            if (free > 0) {
                slots[free] = ke;
                announce("messages.enter", killer, victim, free);
                fire(ke, 0, free, killer.id());
            }
        }
        store.dirty();
        plugin.refreshAll();
    }

    private int firstFree() {
        for (int i = 1; i <= MAX; i++) if (slots[i] == null) return i;
        return 0;
    }

    private void announce(String path, Fighter killer, Fighter victim, int rank) {
        if (!plugin.getConfig().getBoolean("broadcast", true)) return;
        String msg = plugin.getConfig().getString(path);
        if (msg == null || msg.isEmpty()) return;
        msg = msg.replace("{killer}", killer.name())
                .replace("{victim}", victim.name())
                .replace("{rank}", String.valueOf(rank));
        Bukkit.broadcastMessage(KillBoard.color(msg));
    }

    private void fire(Entry e, int oldRank, int newRank, UUID killer) {
        Bukkit.getPluginManager().callEvent(new RankChangeEvent(e.id(), e.name(), e.bot(), oldRank, newRank, killer));
    }

    // ------------------------------------------------------------------ admin

    public boolean setRank(Fighter f, int rank) {
        if (rank < 1 || rank > MAX) return false;
        int old = rankOf(f.id());
        Entry fe = new Entry(f.id(), f.name(), f.bot());
        Entry occupant = slots[rank];
        boolean sameSlot = occupant != null && occupant.id().equals(f.id());
        if (old > 0) slots[old] = sameSlot ? null : occupant; // swap places
        slots[rank] = fe;
        if (occupant != null && !sameSlot) fire(occupant, rank, old, null);
        if (old != rank) fire(fe, old, rank, null);
        store.dirty();
        plugin.refreshAll();
        return true;
    }

    public boolean removeRank(UUID id) {
        int r = rankOf(id);
        if (r == 0) return false;
        Entry e = slots[r];
        slots[r] = null;
        fire(e, r, 0, null);
        store.dirty();
        plugin.refreshAll();
        return true;
    }

    public void resetAll() {
        for (int i = 1; i <= MAX; i++) {
            Entry e = slots[i];
            slots[i] = null;
            if (e != null) fire(e, i, 0, null);
        }
        kills.clear();
        pairTimes.clear();
        store.dirty();
        plugin.refreshAll();
    }

    public boolean addBot(String name) {
        boolean added = botNames.add(name.toLowerCase());
        store.dirty();
        return added;
    }

    public boolean removeBot(String name) {
        boolean removed = botNames.remove(name.toLowerCase());
        store.dirty();
        return removed;
    }

    public List<String> bots() {
        return new ArrayList<>(botNames);
    }
}
