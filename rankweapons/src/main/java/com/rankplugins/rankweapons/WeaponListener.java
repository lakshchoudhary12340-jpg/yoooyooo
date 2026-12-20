package com.rankplugins.rankweapons;

import com.rankplugins.killboard.RankChangeEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Weapon hand-over + all the weapon powers. */
final class WeaponListener implements Listener {
    private final RankWeapons plugin;
    private final WeaponManager mgr;
    private final Map<String, Long> cooldowns = new HashMap<>();
    /** players currently dealing our own extra damage (so powers don't trigger themselves) */
    private final Set<UUID> guard = new HashSet<>();

    WeaponListener(RankWeapons plugin, WeaponManager mgr) {
        this.plugin = plugin;
        this.mgr = mgr;
    }

    // =================================================================== hand-over

    @EventHandler
    public void onRankChange(RankChangeEvent e) {
        UUID id = e.getId();
        String name = e.getName();
        // one tick later, so the kill/death is fully finished first
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player target = Bukkit.getPlayer(id);
            if (target == null) target = Bukkit.getPlayerExact(name);
            if (target != null) mgr.sync(target, true);
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        mgr.sendPack(p);
        Bukkit.getScheduler().runTaskLater(plugin, () -> mgr.sync(p, true), 20L);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> mgr.sync(p, true), 5L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        // the weapon never drops on the ground - it is handed to the killer through the rank change
        e.getDrops().removeIf(i -> mgr.rankWeaponOf(i) != null);
    }

    // =================================================================== anti-dupe / anti-loss

    @EventHandler
    public void onSpawnItem(ItemSpawnEvent e) {
        if (!mgr.allowSpawn && mgr.rankWeaponOf(e.getEntity().getItemStack()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (mgr.rankWeaponOf(e.getItemDrop().getItemStack()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top.getType() == InventoryType.CRAFTING || top.getType() == InventoryType.PLAYER) return;
        boolean clickedTop = e.getClickedInventory() != null && e.getClickedInventory().equals(top);
        ItemStack hotbar = e.getHotbarButton() >= 0 ? e.getWhoClicked().getInventory().getItem(e.getHotbarButton()) : null;
        if (clickedTop && (mgr.rankWeaponOf(e.getCursor()) != null
                || (e.getClick() == ClickType.NUMBER_KEY && mgr.rankWeaponOf(hotbar) != null)
                || e.getClick() == ClickType.SWAP_OFFHAND)) {
            if (mgr.rankWeaponOf(e.getCursor()) != null || mgr.rankWeaponOf(hotbar) != null
                    || mgr.rankWeaponOf(e.getWhoClicked().getInventory().getItemInOffHand()) != null) {
                e.setCancelled(true);
                return;
            }
        }
        if (!clickedTop && e.isShiftClick() && mgr.rankWeaponOf(e.getCurrentItem()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (mgr.rankWeaponOf(e.getOldCursor()) == null) return;
        int topSize = e.getView().getTopInventory().getSize();
        for (int slot : e.getRawSlots()) {
            if (slot < topSize && e.getView().getTopInventory().getType() != InventoryType.CRAFTING) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFrame(PlayerInteractEntityEvent e) {
        if ((e.getRightClicked() instanceof ItemFrame || e.getRightClicked() instanceof ArmorStand)
                && mgr.rankWeaponOf(e.getPlayer().getInventory().getItemInMainHand()) != null) {
            e.setCancelled(true);
        }
    }

    // =================================================================== helpers

    private boolean isTarget(Entity e, Player owner) {
        if (!(e instanceof LivingEntity) || e.equals(owner) || e instanceof ArmorStand || e.isDead()) return false;
        if (e instanceof Player pl) {
            return pl.getGameMode() != GameMode.SPECTATOR && pl.getGameMode() != GameMode.CREATIVE;
        }
        return true;
    }

    private List<LivingEntity> targetsAround(Player p, double r) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : p.getNearbyEntities(r, r, r)) {
            if (isTarget(e, p)) out.add((LivingEntity) e);
        }
        return out;
    }

    /** extra damage that still counts as a kill by {@code src} */
    private void hurt(Player src, LivingEntity t, double dmg) {
        if (t.isDead() || !t.isValid()) return;
        guard.add(src.getUniqueId());
        try {
            t.damage(dmg, src);
        } finally {
            guard.remove(src.getUniqueId());
        }
    }

    private boolean ready(Player p, Weapon w, double seconds) {
        String k = p.getUniqueId() + ":" + w.name();
        long now = System.currentTimeMillis();
        Long until = cooldowns.get(k);
        if (until != null && until > now) {
            String txt = WeaponManager.color("&c" + w.display.replaceAll("&.", "") + " cooldown: "
                    + String.format("%.1f", (until - now) / 1000.0) + "s");
            p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize(txt));
            return false;
        }
        cooldowns.put(k, now + (long) (seconds * 1000));
        return true;
    }

    private void fx(Entity at, Particle particle, int count) {
        at.getWorld().spawnParticle(particle, at.getLocation().add(0, 1, 0), count, 0.4, 0.6, 0.4, 0.05);
    }

    // =================================================================== on-hit powers

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity victim)) return;
        Entity damager = e.getDamager();

        if (damager instanceof Player p) {
            if (guard.contains(p.getUniqueId())) return;
            if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return; // spear jab/charge hits count too
            Weapon w = mgr.weaponOf(p.getInventory().getItemInMainHand());
            if (w != null) melee(e, p, victim, w);
        } else if (damager instanceof AbstractArrow arrow) {
            String id = arrow.getPersistentDataContainer().get(mgr.key(), PersistentDataType.STRING);
            if (Weapon.ICE_BOW.name().equals(id)) {
                e.setDamage(e.getDamage() + 4);
                victim.setFreezeTicks(victim.getMaxFreezeTicks() + 200);
                victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 3));
                fx(victim, Particle.SNOWFLAKE, 40);
                victim.getWorld().playSound(victim.getLocation(), Sound.BLOCK_GLASS_BREAK, 1f, 0.6f);
            }
        }
    }

    private void melee(EntityDamageByEntityEvent e, Player p, LivingEntity victim, Weapon w) {
        switch (w) {
            case GRAVITY_MACE -> {
                victim.setVelocity(new Vector(0, 1.8, 0));
                fx(victim, Particle.PORTAL, 40);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!victim.isValid()) return;
                    victim.setVelocity(new Vector(0, -3, 0));
                    hurt(p, victim, 6);
                    victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.2f);
                }, 18L);
            }
            case FLAME_SWORD -> {
                victim.setFireTicks(200);
                e.setDamage(e.getDamage() + 3);
                fx(victim, Particle.FLAME, 30);
            }
            case THUNDER_AXE -> {
                victim.getWorld().strikeLightningEffect(victim.getLocation());
                e.setDamage(e.getDamage() + 5);
            }
            case VENOM_SPEAR -> {
                victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 160, 2));
                victim.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
                e.setDamage(e.getDamage() + 3);
                fx(victim, Particle.HAPPY_VILLAGER, 25);
            }
            case VAMPIRE_BLADE -> {
                e.setDamage(e.getDamage() + 2);
                double heal = e.getFinalDamage() * 0.5 + 2;
                double max = p.getAttribute(Attribute.MAX_HEALTH) != null ? p.getAttribute(Attribute.MAX_HEALTH).getValue() : 20.0;
                p.setHealth(Math.min(max, p.getHealth() + heal));
                fx(p, Particle.HEART, 6);
                fx(victim, Particle.CRIT, 20);
            }
            case EARTHQUAKE_AXE -> {
                victim.setVelocity(new Vector(0, 0.8, 0));
                for (Entity near : victim.getNearbyEntities(4, 2, 4)) {
                    if (isTarget(near, p) && !near.equals(victim)) {
                        LivingEntity le = (LivingEntity) near;
                        hurt(p, le, 5);
                        le.setVelocity(new Vector(0, 0.7, 0));
                    }
                }
                victim.getWorld().spawnParticle(Particle.BLOCK, victim.getLocation(), 40, 2, 0.3, 2, Material.DIRT.createBlockData());
                victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 0.6f);
            }
            case WIND_SPEAR -> {
                e.setDamage(e.getDamage() + 2);
                Vector push = p.getLocation().getDirection().setY(0);
                if (push.lengthSquared() > 0) push.normalize();
                victim.setVelocity(push.multiply(2.2).setY(0.8));
                fx(victim, Particle.CLOUD, 25);
            }
            case SHADOW_BLADE -> {
                victim.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 80, 0));
                victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
                Vector mine = p.getLocation().getDirection().setY(0);
                Vector theirs = victim.getLocation().getDirection().setY(0);
                if (mine.lengthSquared() > 0 && theirs.lengthSquared() > 0
                        && mine.normalize().dot(theirs.normalize()) > 0.5) {
                    e.setDamage(e.getDamage() * 2); // backstab
                    fx(victim, Particle.CRIT, 30);
                } else {
                    e.setDamage(e.getDamage() + 2);
                }
            }
            default -> { }
        }
    }

    // =================================================================== bows

    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        Weapon w = mgr.weaponOf(e.getBow());
        if (w != Weapon.ICE_BOW && w != Weapon.EXPLOSIVE_BOW) return;
        e.getProjectile().getPersistentDataContainer().set(mgr.key(), PersistentDataType.STRING, w.name());
        e.getProjectile().setVelocity(e.getProjectile().getVelocity().multiply(1.25));
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent e) {
        Projectile pr = e.getEntity();
        String id = pr.getPersistentDataContainer().get(mgr.key(), PersistentDataType.STRING);
        if (id == null) return;
        Location l = pr.getLocation();
        World w = l.getWorld();
        if (Weapon.EXPLOSIVE_BOW.name().equals(id)) {
            Entity src = pr.getShooter() instanceof Entity en ? en : null;
            w.createExplosion(l, 3.5f, false, false, src);
            pr.remove();
        } else if (Weapon.ICE_BOW.name().equals(id)) {
            w.spawnParticle(Particle.SNOWFLAKE, l, 50, 0.6, 0.6, 0.6, 0.05);
        }
    }

    // =================================================================== right-click powers

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        Weapon w = mgr.weaponOf(p.getInventory().getItemInMainHand());
        if (w == null) return;
        switch (w) {
            case GRAVITY_MACE -> gravityPulse(p);
            case FLAME_SWORD -> fireWave(p);
            case THUNDER_AXE -> thunderstorm(p);
            case VENOM_SPEAR -> venomCloud(p);
            case EARTHQUAKE_AXE -> earthquake(p);
            case WIND_SPEAR -> windDash(p);
            case SHADOW_BLADE -> shadowStep(p);
            default -> { }
        }
    }

    private void gravityPulse(Player p) {
        if (!ready(p, Weapon.GRAVITY_MACE, 12)) return;
        List<LivingEntity> targets = targetsAround(p, 8);
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.ENTITY_WITHER_SHOOT, 1f, 0.5f);
        w.spawnParticle(Particle.PORTAL, p.getLocation().add(0, 1, 0), 120, 3, 1, 3, 0.5);
        for (LivingEntity t : targets) t.setVelocity(new Vector(0, 1.7, 0));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (LivingEntity t : targets) {
                if (!t.isValid()) continue;
                t.setVelocity(new Vector(0, -3, 0));
                hurt(p, t, 8);
            }
            w.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
        }, 25L);
    }

    private void fireWave(Player p) {
        if (!ready(p, Weapon.FLAME_SWORD, 8)) return;
        Location start = p.getEyeLocation();
        Vector dir = start.getDirection().normalize();
        World w = p.getWorld();
        Set<UUID> hit = new HashSet<>();
        w.playSound(start, Sound.ITEM_FIRECHARGE_USE, 1f, 0.7f);
        for (int i = 1; i <= 12; i++) {
            Location point = start.clone().add(dir.clone().multiply(i));
            w.spawnParticle(Particle.FLAME, point, 18, 0.4, 0.4, 0.4, 0.02);
            for (Entity en : w.getNearbyEntities(point, 1.5, 1.5, 1.5)) {
                if (isTarget(en, p) && hit.add(en.getUniqueId())) {
                    LivingEntity le = (LivingEntity) en;
                    le.setFireTicks(160);
                    hurt(p, le, 6);
                }
            }
        }
    }

    private void thunderstorm(Player p) {
        if (!ready(p, Weapon.THUNDER_AXE, 15)) return;
        List<LivingEntity> targets = targetsAround(p, 14);
        targets.sort(Comparator.comparingDouble(t -> t.getLocation().distanceSquared(p.getLocation())));
        int n = 0;
        for (LivingEntity t : targets) {
            if (n++ >= 5) break;
            t.getWorld().strikeLightningEffect(t.getLocation());
            t.setFireTicks(40);
            hurt(p, t, 8);
        }
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, 1f);
    }

    private void venomCloud(Player p) {
        if (!ready(p, Weapon.VENOM_SPEAR, 12)) return;
        World w = p.getWorld();
        w.spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1, 0), 80, 3, 1, 3, 0.1);
        w.spawnParticle(Particle.CLOUD, p.getLocation().add(0, 0.5, 0), 40, 3, 0.3, 3, 0.02);
        for (LivingEntity t : targetsAround(p, 6)) {
            t.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 200, 2));
            t.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
            hurt(p, t, 4);
        }
    }

    private void earthquake(Player p) {
        if (!ready(p, Weapon.EARTHQUAKE_AXE, 12)) return;
        World w = p.getWorld();
        w.spawnParticle(Particle.BLOCK, p.getLocation(), 120, 3.5, 0.3, 3.5, Material.DIRT.createBlockData());
        w.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.5f);
        for (LivingEntity t : targetsAround(p, 7)) {
            hurt(p, t, 7);
            t.setVelocity(new Vector(0, 1.1, 0));
        }
    }

    private void windDash(Player p) {
        if (!ready(p, Weapon.WIND_SPEAR, 5)) return;
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() == 0) return;
        p.setVelocity(dir.normalize().multiply(2.4).setY(0.4));
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 30, 0.5, 0.3, 0.5, 0.05);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 1f, 1.4f);
    }

    private void shadowStep(Player p) {
        if (!ready(p, Weapon.SHADOW_BLADE, 6)) return;
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() == 0) return;
        dir.normalize();
        Location from = p.getLocation();
        Location dest = from.clone();
        for (int i = 1; i <= 8; i++) {
            Location next = from.clone().add(dir.clone().multiply(i));
            if (!next.getBlock().isPassable() || !next.clone().add(0, 1, 0).getBlock().isPassable()) break;
            dest = next;
        }
        if (dest.distanceSquared(from) < 1) return;
        World w = p.getWorld();
        w.spawnParticle(Particle.PORTAL, from.clone().add(0, 1, 0), 40, 0.3, 0.6, 0.3, 0.3);
        p.teleport(dest);
        w.spawnParticle(Particle.PORTAL, dest.clone().add(0, 1, 0), 40, 0.3, 0.6, 0.3, 0.3);
        w.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.2f);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 2));
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 40, 0));
    }
}
