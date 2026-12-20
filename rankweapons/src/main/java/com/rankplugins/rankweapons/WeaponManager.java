package com.rankplugins.rankweapons;

import com.rankplugins.killboard.KillBoard;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Builds weapon items and keeps every player's inventory matching their rank. */
public final class WeaponManager {
    private final RankWeapons plugin;
    private final NamespacedKey key;
    private final NamespacedKey grantedKey;
    /** true only while we deliberately drop a weapon (inventory full). */
    boolean allowSpawn = false;

    WeaponManager(RankWeapons plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "weapon");
        this.grantedKey = new NamespacedKey(plugin, "granted");
    }

    /** Custom textures are only used once a resource pack URL is set in config.yml. */
    public boolean modelsEnabled() {
        return !plugin.getConfig().getString("resource-pack.url", "").isBlank();
    }

    private NamespacedKey expectedModel(Weapon w) {
        return modelsEnabled() ? new NamespacedKey("rankweapons", w.name().toLowerCase()) : null;
    }

    /** Sends the weapon texture pack to a player (does nothing if no URL is configured). */
    public void sendPack(Player p) {
        if (!modelsEnabled()) return;
        try {
            String url = plugin.getConfig().getString("resource-pack.url", "").trim();
            String sha = plugin.getConfig().getString("resource-pack.sha1", "").trim();
            byte[] hash = null;
            if (sha.length() == 40) {
                hash = new byte[20];
                for (int i = 0; i < 20; i++) {
                    hash[i] = (byte) Integer.parseInt(sha.substring(i * 2, i * 2 + 2), 16);
                }
            }
            String prompt = color(plugin.getConfig().getString("resource-pack.prompt", ""));
            boolean force = plugin.getConfig().getBoolean("resource-pack.force", true);
            p.setResourcePack(url, hash, prompt.isEmpty() ? null : prompt, force);
        } catch (Exception ignored) {
            // fake-player bots have no connection; bad sha1 text etc.
        }
    }

    public NamespacedKey key() { return key; }

    public static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    public ItemStack create(Weapon w) {
        return create(w, false);
    }

    /** granted = handed out by an admin command; it is not tied to a rank and never removed automatically. */
    public ItemStack create(Weapon w, boolean granted) {
        Material mat = Material.matchMaterial(w.material);
        if (mat == null) mat = Material.matchMaterial(w.fallback);
        ItemStack item = new ItemStack(mat);
        ItemMeta m = item.getItemMeta();
        m.setDisplayName(color(w.display));

        List<String> lore = new ArrayList<>();
        lore.add(color("&8Rank #" + w.rank + " legendary weapon"));
        lore.add("");
        for (String l : w.lore) lore.add(color(l));
        lore.add("");
        lore.add(color(granted ? "&dEvent weapon - not tied to a rank" : "&4Kill the owner to take it!"));
        m.setLore(lore);

        m.setUnbreakable(true);
        m.setEnchantmentGlintOverride(true);
        if (w.bow) {
            m.addEnchant(Enchantment.POWER, 10, true);
            m.addEnchant(Enchantment.INFINITY, 1, true);
        } else {
            m.addEnchant(Enchantment.SHARPNESS, 6, true);
            if (mat.name().endsWith("_SPEAR")) m.addEnchant(Enchantment.LUNGE, 3, true);
        }
        m.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        NamespacedKey model = expectedModel(w);
        if (model != null) m.setItemModel(model);
        m.getPersistentDataContainer().set(key, PersistentDataType.STRING, w.name());
        if (granted) m.getPersistentDataContainer().set(grantedKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(m);
        return item;
    }

    public Weapon weaponOf(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (id == null) return null;
        try {
            return Weapon.valueOf(id);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public boolean isGranted(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(grantedKey, PersistentDataType.BYTE);
    }

    /** Only the weapons that belong to a rank (not the ones given with /rw give). */
    public Weapon rankWeaponOf(ItemStack item) {
        Weapon w = weaponOf(item);
        return (w != null && !isGranted(item)) ? w : null;
    }

    /** Gives an event weapon that stays with the player. */
    public void give(Player p, Weapon w) {
        ItemStack item = create(w, true);
        Map<Integer, ItemStack> left = p.getInventory().addItem(item);
        if (!left.isEmpty()) p.getWorld().dropItem(p.getLocation(), item);
        if (w.bow && !p.getInventory().contains(Material.ARROW)) {
            p.getInventory().addItem(new ItemStack(Material.ARROW, 1));
        }
        p.sendMessage(color("&6&l\u2694 &eYou received the " + w.display + "&e!"));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
    }

    /** Removes event weapons from a player. Returns how many were removed. */
    public int clearGranted(Player p) {
        int removed = 0;
        for (Inventory inv : new Inventory[]{p.getInventory(), p.getEnderChest()}) {
            ItemStack[] c = inv.getContents();
            for (int i = 0; i < c.length; i++) {
                if (weaponOf(c[i]) != null && isGranted(c[i])) {
                    inv.setItem(i, null);
                    removed++;
                }
            }
        }
        return removed;
    }

    /** Removes every custom weapon except one copy of {@code keep}. Returns how many copies of keep remain. */
    private int scrub(Inventory inv, Weapon keep, int alreadyFound) {
        int found = alreadyFound;
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            Weapon w = rankWeaponOf(contents[i]);
            if (w == null) continue;
            if (w == keep && found == 0) {
                found++;
                // refresh old copies if the texture setting changed
                if (!Objects.equals(contents[i].getItemMeta().getItemModel(), expectedModel(w))) {
                    inv.setItem(i, create(w));
                }
                continue;
            }
            inv.setItem(i, null);
        }
        return found;
    }

    /** Makes the player's inventory match their current rank. */
    public void sync(Player p, boolean announce) {
        if (p.isDead()) return; // handled again on respawn
        int rank = KillBoard.get().ranks().rankOf(p);
        Weapon want = Weapon.byRank(rank);

        int found = 0;
        Weapon onCursor = rankWeaponOf(p.getItemOnCursor());
        if (onCursor != null) {
            if (onCursor == want) found = 1;
            else p.setItemOnCursor(null);
        }
        found = scrub(p.getInventory(), want, found);
        scrub(p.getEnderChest(), null, 0);

        if (want == null || found > 0) return;

        ItemStack item = create(want);
        Map<Integer, ItemStack> left = p.getInventory().addItem(item);
        if (!left.isEmpty()) {
            allowSpawn = true;
            try {
                p.getWorld().dropItem(p.getLocation(), item);
            } finally {
                allowSpawn = false;
            }
        }
        if (want.bow && !p.getInventory().contains(Material.ARROW)) {
            p.getInventory().addItem(new ItemStack(Material.ARROW, 1));
        }
        if (announce) {
            p.sendMessage(color("&6&l⚔ &eYou are rank &6#" + want.rank + " &e- you received the " + want.display + "&e!"));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 0.8f);
        }
    }
}
