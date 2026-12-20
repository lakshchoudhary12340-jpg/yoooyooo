package com.rankplugins.killboard;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.plugin.java.JavaPlugin;

public final class KillBoard extends JavaPlugin {
    private static KillBoard instance;

    private Store store;
    private RankManager ranks;
    private BoardManager boards;
    private TagManager tags;
    private KillListener listener;

    public static KillBoard get() { return instance; }
    public RankManager ranks() { return ranks; }
    public BoardManager boards() { return boards; }
    public TagManager tags() { return tags; }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        store = new Store(this);
        ranks = new RankManager(this, store);
        boards = new BoardManager(this, store);
        tags = new TagManager(this);
        ranks.load();
        boards.load();

        listener = new KillListener(this);
        getServer().getPluginManager().registerEvents(listener, this);
        getServer().getPluginManager().registerEvents(new BoardProtect(this), this);

        KillBoardCommand cmd = new KillBoardCommand(this);
        getCommand("killboard").setExecutor(cmd);
        getCommand("killboard").setTabCompleter(cmd);

        long period = Math.max(10, getConfig().getInt("refresh-ticks", 40));
        Bukkit.getScheduler().runTaskTimer(this, this::refreshAll, 40L, period);
        Bukkit.getScheduler().runTaskTimer(this, this::saveIfDirty, 600L, 600L);
        Bukkit.getScheduler().runTaskTimer(this, boards::effects, 60L, 10L);
        getLogger().info("KillBoard enabled. Use /kb help");
    }

    @Override
    public void onDisable() {
        saveAll();
        if (boards != null) boards.removeAll();
        if (tags != null) tags.clear();
    }

    /** Redraws billboards and name tags. */
    public void refreshAll() {
        boards.tick();
        tags.update();
        listener.purge();
    }

    private void saveIfDirty() {
        if (store.isDirty()) saveAll();
    }

    private void saveAll() {
        if (store == null) return;
        ranks.flush();
        boards.flush();
        store.save();
    }

    public static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
