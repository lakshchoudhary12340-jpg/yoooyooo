package com.rankplugins.rankweapons;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class RankWeapons extends JavaPlugin implements TabExecutor {
    private WeaponManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        manager = new WeaponManager(this);
        getServer().getPluginManager().registerEvents(new WeaponListener(this, manager), this);
        getCommand("rankweapons").setExecutor(this);
        getCommand("rankweapons").setTabCompleter(this);
        // safety net: keeps everyone's inventory correct even if something odd happens
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) manager.sync(p, false);
        }, 100L, 100L);
        getLogger().info("RankWeapons enabled.");
    }

    private void msg(CommandSender s, String m) {
        s.sendMessage(WeaponManager.color(m));
    }

    private void help(CommandSender s) {
        msg(s, "&6&l━━ Rank weapons ━━");
        msg(s, "&e/rw list &7- the 10 weapons");
        if (!s.hasPermission("rankweapons.admin")) return;
        msg(s, "&e/rw give <player> <weapon|all> &7- give an event weapon (name, part of name, or rank 1-10)");
        msg(s, "&e/rw giveall <weapon|all> &7- give it to every online player");
        msg(s, "&e/rw clear <player|all> &7- remove event weapons (rank weapons are never touched)");
        msg(s, "&e/rw sync &7- re-check everyone's rank weapon");
        msg(s, "&7Event weapons are not tied to a rank: they stay in the inventory, can be dropped, and work like the real ones.");
    }

    private void giveTo(Player p, Weapon w) {
        if (w == null) {
            for (Weapon each : Weapon.values()) manager.give(p, each);
        } else {
            manager.give(p, w);
        }
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String sub = a.length == 0 ? "help" : a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            msg(s, "&6&l━━ Rank weapons ━━");
            for (Weapon w : Weapon.values()) msg(s, "&e#" + w.rank + " &7- " + w.display);
            return true;
        }
        if (!sub.equals("help") && !s.hasPermission("rankweapons.admin")) {
            msg(s, "&cYou don't have permission.");
            return true;
        }
        switch (sub) {
            case "sync" -> {
                for (Player p : Bukkit.getOnlinePlayers()) manager.sync(p, true);
                msg(s, "&aSynced rank weapons for all online players.");
            }
            case "give" -> {
                if (a.length < 3) { msg(s, "&cUsage: /rw give <player> <weapon|all>"); return true; }
                Player p = Bukkit.getPlayerExact(a[1]);
                if (p == null) { msg(s, "&cThat player is not online."); return true; }
                Weapon w = a[2].equalsIgnoreCase("all") ? null : Weapon.parse(a[2]);
                if (w == null && !a[2].equalsIgnoreCase("all")) { msg(s, "&cUnknown weapon. Use /rw list"); return true; }
                giveTo(p, w);
                msg(s, "&aGave " + (w == null ? "all 10 weapons" : w.display) + " &ato &e" + p.getName() + "&a.");
            }
            case "giveall" -> {
                if (a.length < 2) { msg(s, "&cUsage: /rw giveall <weapon|all>"); return true; }
                Weapon w = a[1].equalsIgnoreCase("all") ? null : Weapon.parse(a[1]);
                if (w == null && !a[1].equalsIgnoreCase("all")) { msg(s, "&cUnknown weapon. Use /rw list"); return true; }
                int n = 0;
                for (Player p : Bukkit.getOnlinePlayers()) {
                    giveTo(p, w);
                    n++;
                }
                msg(s, "&aGave " + (w == null ? "all 10 weapons" : w.display) + " &ato &e" + n + " &aplayers.");
            }
            case "clear" -> {
                if (a.length < 2) { msg(s, "&cUsage: /rw clear <player|all>"); return true; }
                int removed = 0;
                if (a[1].equalsIgnoreCase("all")) {
                    for (Player p : Bukkit.getOnlinePlayers()) removed += manager.clearGranted(p);
                } else {
                    Player p = Bukkit.getPlayerExact(a[1]);
                    if (p == null) { msg(s, "&cThat player is not online."); return true; }
                    removed = manager.clearGranted(p);
                }
                msg(s, "&aRemoved &e" + removed + " &aevent weapon(s).");
            }
            default -> help(s);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        boolean admin = s.hasPermission("rankweapons.admin");
        if (a.length == 1) {
            out.add("list");
            if (admin) out.addAll(List.of("give", "giveall", "clear", "sync"));
        } else if (admin && a.length == 2 && (a[0].equalsIgnoreCase("give") || a[0].equalsIgnoreCase("clear"))) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
            if (a[0].equalsIgnoreCase("clear")) out.add("all");
        } else if (admin && ((a.length == 3 && a[0].equalsIgnoreCase("give")) || (a.length == 2 && a[0].equalsIgnoreCase("giveall")))) {
            out.add("all");
            for (Weapon w : Weapon.values()) out.add(w.name().toLowerCase());
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
