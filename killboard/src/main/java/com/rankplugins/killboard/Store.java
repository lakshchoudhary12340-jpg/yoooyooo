package com.rankplugins.killboard;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

/** Tiny wrapper around plugins/KillBoard/data.yml. */
final class Store {
    final YamlConfiguration yml;
    private final File file;
    private boolean dirty;

    Store(JavaPlugin plugin) {
        plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "data.yml");
        this.yml = YamlConfiguration.loadConfiguration(file);
    }

    void dirty() { dirty = true; }
    boolean isDirty() { return dirty; }

    void save() {
        try {
            yml.save(file);
            dirty = false;
        } catch (IOException ex) {
            Bukkit.getLogger().warning("[KillBoard] Could not save data.yml: " + ex.getMessage());
        }
    }
}
