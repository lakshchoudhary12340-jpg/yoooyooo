package com.rankplugins.killboard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** Shows "[#1]" above players' heads (and in the tab list) using scoreboard teams. */
final class TagManager {
    private static final NamedTextColor[] COLORS = {
            NamedTextColor.GOLD, NamedTextColor.WHITE, NamedTextColor.RED,
            NamedTextColor.YELLOW, NamedTextColor.YELLOW,
            NamedTextColor.GREEN, NamedTextColor.GREEN,
            NamedTextColor.AQUA, NamedTextColor.AQUA, NamedTextColor.AQUA
    };

    private final KillBoard plugin;

    TagManager(KillBoard plugin) {
        this.plugin = plugin;
    }

    private Scoreboard board() {
        return Bukkit.getScoreboardManager().getMainScoreboard();
    }

    private Team team(int rank) {
        String name = String.format("kb_%02d", rank);
        Team t = board().getTeam(name);
        if (t == null) {
            t = board().registerNewTeam(name);
            t.color(COLORS[rank - 1]);
            t.prefix(Component.text("[#" + rank + "] ", COLORS[rank - 1], TextDecoration.BOLD));
        }
        return t;
    }

    void update() {
        if (!plugin.getConfig().getBoolean("tag.enabled", true)) {
            clear();
            return;
        }
        RankManager rm = plugin.ranks();
        for (int r = 1; r <= RankManager.MAX; r++) {
            Team t = team(r);
            Set<String> want = new HashSet<>();
            RankManager.Entry en = rm.entry(r);
            if (en != null) {
                Entity ent = rm.findEntity(en);
                if (ent != null) want.add(ent instanceof Player ? ent.getName() : ent.getUniqueId().toString());
            }
            for (String s : new ArrayList<>(t.getEntries())) {
                if (!want.contains(s)) t.removeEntry(s);
            }
            for (String s : want) {
                if (!t.hasEntry(s)) t.addEntry(s);
            }
        }
    }

    void clear() {
        for (int r = 1; r <= RankManager.MAX; r++) {
            Team t = board().getTeam(String.format("kb_%02d", r));
            if (t != null) t.unregister();
        }
    }
}
